package app.amend.messenger.core.eco

import app.amend.messenger.core.eco.EcoSync.Book
import app.amend.messenger.core.eco.EcoSync.Tree
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EcoSyncTest {
    private val seed = { i: Int -> "%02x".format(i % 256) + "aa" }
    private val phone = "a".repeat(16)
    private val web = "b".repeat(16)
    private val old = "c".repeat(16)

    private fun earn(b: Book, dev: String, at: Long, points: Long, day: String = "2026-11-29") =
        EcoSync.update(b, dev, at) { it.copy(points = it.points + points, activeDays = it.activeDays + day) }

    @Test fun pointsFromEveryDeviceAddUp() {
        var p = earn(Book(), phone, 1000, 250)
        var w = earn(Book(), web, 1000, 80)
        w = EcoSync.receive(w, p, web)
        p = EcoSync.receive(p, w, phone)
        val vp = EcoSync.view(p, seed)
        val vw = EcoSync.view(w, seed)
        assertEquals(330, vp.points)
        assertEquals(vp, vw)
        assertEquals(3, vp.trees.size)
    }

    @Test fun duplicatesAndAnyOrderGiveTheSameForest() {
        val a = earn(Book(), phone, 10, 120)
        val a2 = earn(a, phone, 20, 30)
        val b = earn(Book(), web, 15, 50)
        val c = earn(Book(), old, 5, 300)
        val messages = listOf(a, a2, b, c, a, b, a2)
        val orders = listOf(messages, messages.reversed(), messages.shuffled(java.util.Random(7)), messages.shuffled(java.util.Random(42)))
        val views = orders.map { order -> EcoSync.view(order.fold(Book()) { acc, m -> EcoSync.receive(acc, m, "d".repeat(16)) }, seed) }
        views.forEach { assertEquals(views[0], it) }
        assertEquals(150 + 50 + 300, views[0].points)
    }

    @Test fun anOlderEntryNeverReplacesANewerOne() {
        val newer = earn(earn(Book(), phone, 10, 100), phone, 20, 100)
        val older = earn(Book(), phone, 10, 100)
        val got = EcoSync.receive(EcoSync.receive(Book(), newer, web), older, web)
        assertEquals(200, EcoSync.view(got, seed).points)
    }

    @Test fun myOwnPartIsOnlyMine() {
        val mine = earn(Book(), web, 50, 40)
        val forged = earn(Book(), web, 99, 9000)
        assertEquals(40, EcoSync.view(EcoSync.receive(mine, forged, web), seed).points)
    }

    @Test fun aRetiredDeviceStillCountsForADeviceLinkedLater() {
        val withOld = EcoSync.receive(earn(Book(), phone, 10, 100), earn(Book(), old, 5, 200), phone)
        // the browser hears only from the phone, which passes the old device's part along
        val browser = EcoSync.receive(Book(), withOld, web)
        assertEquals(300, EcoSync.view(browser, seed).points)
    }

    @Test fun aNewForestClearsEveryDevice() {
        var p = earn(Book(), phone, 10, 500)
        var w = EcoSync.receive(Book(), p, web)
        w = EcoSync.reset(w, 2000)
        w = earn(w, web, 2001, 10)
        p = EcoSync.receive(p, w, phone)
        assertEquals(1, p.epoch)
        assertEquals(10, EcoSync.view(p, seed).points)
        assertTrue(p.devices[phone] == null)
        // the old forest arriving late can't come back
        p = EcoSync.receive(p, earn(Book(), old, 3000, 999), phone)
        assertEquals(10, EcoSync.view(p, seed).points)
    }

    @Test fun twoResetsAtOnceSettleOnTheSameForest() {
        val base = earn(Book(), phone, 10, 500)
        val r1 = earn(EcoSync.reset(base, 2000), phone, 2001, 5)
        val r2 = earn(EcoSync.reset(EcoSync.receive(Book(), base, web), 2500), web, 2501, 7)
        val x = EcoSync.receive(r1, r2, phone)
        val y = EcoSync.receive(r2, r1, web)
        assertEquals(EcoSync.view(x, seed), EcoSync.view(y, seed))
        assertEquals(2500, x.resetAt)
    }

    @Test fun treesKeepTheirSeedsAndEveryoneGrowsTheSameNewOnes() {
        val legacy = EcoSync.update(Book(), phone, 10) {
            it.copy(points = 230, trees = mapOf(0 to Tree("ff01", 100), 1 to Tree("ee02", 200)))
        }
        val v = EcoSync.view(EcoSync.receive(earn(Book(), web, 5, 80), legacy, web), seed)
        assertEquals(listOf("ff01", "ee02", seed(2)), v.trees.map { it.second.seed })
    }

    @Test fun dailyCapsAndOnceADayThingsUseTheMergedView() {
        val today = "2026-11-29"
        val p = EcoSync.update(Book(), phone, 10) { it.copy(msgPoints = mapOf(today to 30), challenges = mapOf(today to "bike"), bonus = mapOf(today to "e")) }
        val w = EcoSync.update(EcoSync.receive(Book(), p, web), web, 11) { it.copy(msgPoints = mapOf(today to 5), challenges = mapOf(today to "bag"), bonus = mapOf(today to "c")) }
        val v = EcoSync.view(w, seed)
        assertEquals(5, EcoSync.messagePointsLeft(v, today))
        assertEquals("bag", v.challenges[today]) // a clash settles on the smallest id
        assertEquals("ce", v.bonus[today])
    }

    @Test fun streakFromTheUnionOfActiveDays() {
        val p = EcoSync.update(Book(), phone, 1) { it.copy(activeDays = setOf("2026-11-26", "2026-11-28")) }
        val w = EcoSync.receive(EcoSync.update(Book(), web, 1) { it.copy(activeDays = setOf("2026-11-27", "2026-11-29")) }, p, web)
        val prev = { d: String -> java.time.LocalDate.parse(d).minusDays(1).toString() }
        assertEquals(4, EcoSync.view(w, seed).streak("2026-11-29", prev))
    }

    @Test fun jsonRoundTripAndBadInput() {
        val b = EcoSync.update(Book(3, 77), phone, 10) {
            it.copy(points = 5, msgPoints = mapOf("2026-11-29" to 5), challenges = mapOf("2026-11-29" to "bike"),
                achievements = mapOf("trees:BRONZE" to 99), trees = mapOf(0 to Tree("abcd", 1)), activeDays = setOf("2026-11-29"))
        }
        val back = EcoSync.fromJson(EcoSync.toJson(b))
        assertNotNull(back)
        assertEquals(b, back)
        assertNull(EcoSync.fromJson("not json"))
        assertNull(EcoSync.fromJson("""{"v":2,"devices":{}}"""))
        val weird = EcoSync.fromJson("""{"v":1,"epoch":0,"devices":{"../x":{"at":1,"c":{}},"${"a".repeat(16)}":{"at":1,"c":{"points":-5,"days":["nope","2026-01-01"]}}}}""")!!
        assertEquals(setOf("a".repeat(16)), weird.devices.keys)
        assertEquals(0, weird.devices.values.first().part.points)
        assertEquals(setOf("2026-01-01"), weird.devices.values.first().part.activeDays)
    }
}
