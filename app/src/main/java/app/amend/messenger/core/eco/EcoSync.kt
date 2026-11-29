package app.amend.messenger.core.eco

import app.amend.messenger.core.json.Json

/**
 * One forest for the whole account: each device (phone, amend Web) keeps its own part, and the
 * parts are summed or merged into the forest everyone sees. The parts travel between the
 * account's own devices with Full protection (kind 1411, see docs/ECO_SYNC.md); amend Web has the
 * same rules in TypeScript, and web/interop checks both give identical results.
 *
 * Pure Kotlin: no Android, no clock (days are ISO dates passed in).
 */
object EcoSync {
    const val VERSION = 1
    const val PER_TREE = 100
    const val DAILY_MESSAGE_CAP = 40
    const val KEEP_DAYS = 120
    const val MSG_DAYS = 7
    const val BONUS_EFFICIENT = "e"
    const val BONUS_CARBON = "c"

    /** A tree as stored: its seed (species) and when it finished growing (ms). */
    data class Tree(val seed: String, val grownAt: Long)

    /** What one device did in the current epoch. */
    data class Part(
        val points: Long = 0,
        /** day → message points earned that day (last [MSG_DAYS] days) */
        val msgPoints: Map<String, Long> = emptyMap(),
        val messagesSent: Long = 0,
        val messagesReceived: Long = 0,
        val bytesSent: Long = 0,
        val bytesReceived: Long = 0,
        val dailyBytes: Map<String, Long> = emptyMap(),
        val co2: Long = 0,
        val dailyAvoided: Map<String, Long> = emptyMap(),
        /** day → challenge id */
        val challenges: Map<String, String> = emptyMap(),
        /** day → bonus flags ("e", "c", or both) */
        val bonus: Map<String, String> = emptyMap(),
        val activeDays: Set<String> = emptySet(),
        /** "id:TIER" → unix seconds */
        val achievements: Map<String, Long> = emptyMap(),
        /** tree index → tree */
        val trees: Map<Int, Tree> = emptyMap(),
    )

    /** One device's entry: its part, when it last changed (ms), and the epoch it belongs to. */
    data class Entry(val at: Long, val part: Part)

    /** Everything a device knows: the epoch, and every device's latest entry in it. */
    data class Book(
        val epoch: Long = 0,
        val resetAt: Long = 0,
        val devices: Map<String, Entry> = emptyMap(),
    )

    /** The account's forest: what every screen shows. */
    data class View(
        val points: Long,
        val trees: List<Pair<Int, Tree>>,
        val messagesSent: Long,
        val messagesReceived: Long,
        val bytesSent: Long,
        val bytesReceived: Long,
        val dailyBytes: Map<String, Long>,
        val co2: Long,
        val dailyAvoided: Map<String, Long>,
        val challenges: Map<String, String>,
        val bonus: Map<String, String>,
        val activeDays: Set<String>,
        val achievements: Map<String, Long>,
        val msgPoints: Map<String, Long>,
    ) {
        /** Days in a row up to [today] (or up to yesterday, if today isn't active yet). */
        fun streak(today: String, previousDay: (String) -> String): Int {
            var day = if (today in activeDays) today else previousDay(today)
            var n = 0
            while (day in activeDays) { n++; day = previousDay(day) }
            return n
        }
    }

    // ------------------------------------------------------------------ merging

    /** Merges what another device sent into [mine]. My own entry ([self]) is only ever mine. */
    fun receive(mine: Book, theirs: Book, self: String): Book {
        val newer = theirs.epoch > mine.epoch || (theirs.epoch == mine.epoch && theirs.resetAt > mine.resetAt)
        val base = if (newer) {
            // they started a new forest: everything before it, mine included, is gone
            Book(theirs.epoch, theirs.resetAt, emptyMap())
        } else mine
        if (theirs.epoch != base.epoch || theirs.resetAt != base.resetAt) return base
        val out = base.devices.toMutableMap()
        for ((id, e) in theirs.devices) {
            if (id == self) continue // my own part is only ever written by me
            val have = out[id]
            if (have == null || e.at > have.at) out[id] = e
        }
        return base.copy(devices = out)
    }

    /** Starts a new forest for the whole account. */
    fun reset(mine: Book, now: Long): Book = Book(mine.epoch + 1, now, emptyMap())

    /** Updates my own part. */
    fun update(mine: Book, self: String, now: Long, change: (Part) -> Part): Book {
        val old = mine.devices[self]
        val part = change(old?.part ?: Part())
        val at = maxOf(now, (old?.at ?: 0) + 1)
        return mine.copy(devices = mine.devices + (self to Entry(at, part)))
    }

    /** The account's forest from every device's part. */
    fun view(book: Book, seedFor: (Int) -> String): View {
        val parts = book.devices.values.map { it.part }
        fun sumMaps(f: (Part) -> Map<String, Long>) =
            parts.flatMap { f(it).entries }.groupBy({ it.key }, { it.value }).mapValues { (_, v) -> v.sum() }
        val points = parts.sumOf { it.points }
        val challenges = sortedMapOf<String, String>()
        for (p in parts) for ((d, id) in p.challenges) challenges[d] = listOfNotNull(challenges[d], id).min()
        val bonus = sortedMapOf<String, String>()
        for (p in parts) for ((d, f) in p.bonus) bonus[d] = ((bonus[d] ?: "") + f).toSet().sorted().joinToString("")
        val achievements = mutableMapOf<String, Long>()
        for (p in parts) for ((k, t) in p.achievements) achievements[k] = minOf(t, achievements[k] ?: t)
        val known = mutableMapOf<Int, Tree>()
        for (p in parts) for ((i, t) in p.trees) {
            val have = known[i]
            if (have == null || t.grownAt < have.grownAt || (t.grownAt == have.grownAt && t.seed < have.seed)) known[i] = t
        }
        val count = (points / PER_TREE).toInt()
        val latestGrown = known.values.maxOfOrNull { it.grownAt } ?: 0L
        val trees = (0 until count).map { i -> i to (known[i] ?: Tree(seedFor(i), latestGrown)) }
        return View(
            points = points,
            trees = trees,
            messagesSent = parts.sumOf { it.messagesSent },
            messagesReceived = parts.maxOfOrNull { it.messagesReceived } ?: 0,
            bytesSent = parts.sumOf { it.bytesSent },
            bytesReceived = parts.sumOf { it.bytesReceived },
            dailyBytes = sumMaps { it.dailyBytes }.toSortedMap(),
            co2 = parts.sumOf { it.co2 },
            dailyAvoided = sumMaps { it.dailyAvoided }.toSortedMap(),
            challenges = challenges,
            bonus = bonus,
            activeDays = parts.flatMap { it.activeDays }.toSortedSet(),
            achievements = achievements.toSortedMap(),
            msgPoints = sumMaps { it.msgPoints }.toSortedMap(),
        )
    }

    /** Message points still allowed today, all devices together. */
    fun messagePointsLeft(view: View, today: String): Long =
        (DAILY_MESSAGE_CAP - (view.msgPoints[today] ?: 0)).coerceAtLeast(0)

    /** Keeps day-keyed maps and sets to their windows (sorted ISO dates sort by date). */
    fun trim(p: Part, today: String): Part {
        fun <V> Map<String, V>.keepLast(n: Int): Map<String, V> =
            entries.filter { it.key <= today }.sortedBy { it.key }.takeLast(n).associate { it.key to it.value }
        return p.copy(
            msgPoints = p.msgPoints.keepLast(MSG_DAYS),
            dailyBytes = p.dailyBytes.keepLast(30),
            dailyAvoided = p.dailyAvoided.keepLast(30),
            activeDays = p.activeDays.sorted().takeLast(KEEP_DAYS).toSet(),
            bonus = p.bonus.keepLast(KEEP_DAYS),
        )
    }

    // ------------------------------------------------------------------ JSON (the wire format)

    fun toJson(b: Book): String = Json.write(
        linkedMapOf(
            "v" to VERSION, "epoch" to b.epoch, "resetAt" to b.resetAt,
            "devices" to b.devices.toSortedMap().mapValues { (_, e) -> linkedMapOf("at" to e.at, "c" to partMap(e.part)) },
        ),
    )

    private fun partMap(p: Part): Map<String, Any?> = linkedMapOf(
        "points" to p.points, "msg" to p.msgPoints.toSortedMap(),
        "sent" to p.messagesSent, "recv" to p.messagesReceived,
        "bs" to p.bytesSent, "br" to p.bytesReceived, "db" to p.dailyBytes.toSortedMap(),
        "co2" to p.co2, "da" to p.dailyAvoided.toSortedMap(),
        "ch" to p.challenges.toSortedMap(), "bonus" to p.bonus.toSortedMap(),
        "days" to p.activeDays.sorted(), "ach" to p.achievements.toSortedMap(),
        "trees" to p.trees.toSortedMap().map { (i, t) -> linkedMapOf("i" to i, "seed" to t.seed, "at" to t.grownAt) },
    )

    private val DAY = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val HEX = Regex("^[0-9a-f]{2,128}$")
    private const val MAX_DEVICES = 32

    /** Reads a sync message; null if it isn't one. Bounded, so a broken one can't grow without end. */
    @Suppress("UNCHECKED_CAST")
    fun fromJson(json: String): Book? = runCatching {
        if (json.length > 400_000) return null
        val m = Json.parseObject(json)
        if ((m["v"] as? Number)?.toInt() != VERSION) return null
        val devices = (m["devices"] as? Map<String, Any?>).orEmpty().entries
            .filter { HEX.matches(it.key) && it.key.length == 16 }.take(MAX_DEVICES)
            .mapNotNull { (id, v) ->
                val e = v as? Map<String, Any?> ?: return@mapNotNull null
                val at = (e["at"] as? Number)?.toLong() ?: return@mapNotNull null
                id to Entry(at, part(e["c"] as? Map<String, Any?> ?: return@mapNotNull null))
            }.toMap()
        Book((m["epoch"] as? Number)?.toLong() ?: 0, (m["resetAt"] as? Number)?.toLong() ?: 0, devices)
    }.getOrNull()

    @Suppress("UNCHECKED_CAST")
    private fun part(c: Map<String, Any?>): Part {
        fun n(k: String) = ((c[k] as? Number)?.toLong() ?: 0).coerceIn(0, Long.MAX_VALUE / 4)
        fun days(k: String, limit: Int) = (c[k] as? Map<String, Any?>).orEmpty().entries
            .filter { DAY.matches(it.key) }.sortedBy { it.key }.takeLast(limit)
        fun numMap(k: String, limit: Int) = days(k, limit).associate { it.key to ((it.value as? Number)?.toLong() ?: 0).coerceAtLeast(0) }
        fun strMap(k: String, limit: Int) = days(k, limit).associate { it.key to it.value.toString().take(40) }
        return Part(
            points = n("points"), msgPoints = numMap("msg", MSG_DAYS),
            messagesSent = n("sent"), messagesReceived = n("recv"),
            bytesSent = n("bs"), bytesReceived = n("br"), dailyBytes = numMap("db", 31),
            co2 = n("co2"), dailyAvoided = numMap("da", 31),
            challenges = strMap("ch", 5000),
            bonus = strMap("bonus", KEEP_DAYS).mapValues { (_, f) -> f.filter { it == 'e' || it == 'c' } },
            activeDays = (c["days"] as? List<Any?>).orEmpty().map { it.toString() }.filter { DAY.matches(it) }.sorted().takeLast(KEEP_DAYS).toSet(),
            achievements = (c["ach"] as? Map<String, Any?>).orEmpty().entries.take(500)
                .filter { it.key.length <= 60 }.associate { it.key to ((it.value as? Number)?.toLong() ?: 0) },
            trees = (c["trees"] as? List<Any?>).orEmpty().take(100_000).mapNotNull { t ->
                val tm = t as? Map<String, Any?> ?: return@mapNotNull null
                val i = (tm["i"] as? Number)?.toInt()?.takeIf { it >= 0 } ?: return@mapNotNull null
                val seed = (tm["seed"] as? String)?.takeIf { HEX.matches(it) } ?: return@mapNotNull null
                i to Tree(seed, (tm["at"] as? Number)?.toLong() ?: 0)
            }.toMap(),
        )
    }
}
