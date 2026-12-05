package app.amend.messenger.util

import android.content.Context
import app.amend.messenger.ui.theme.AppThemes
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.chrono.HijrahChronology
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.math.sin

/** Festivals amend celebrates by itself, every year, with no app update. */
enum class Festival(val themeId: String) {
    CHRISTMAS("christmas"),
    NEW_YEAR("newyear"),
    EID("eid"),
    PUJA("puja"),
}

/**
 * When each festival is, worked out on the phone (nothing is downloaded):
 *  - Christmas: 1–25 December
 *  - New Year: 30 December – 2 January
 *  - Eid al-Fitr and Eid al-Adha: from the Islamic (Hijri, Umm al-Qura) calendar built into
 *    Android, from the day before until three days after (moon sighting differs by country)
 *  - Durga Puja: Shashthi to Bijoya Dashami, from the new moon of Mahalaya (the new moon while
 *    the sun is in Kanya, mid-September to mid-October), worked out astronomically
 */
object FestivalCalendar {
    data class Occasion(val festival: Festival, val key: String)

    fun at(date: LocalDate): Occasion? {
        val y = date.year
        if (date.monthValue == 12 && date.dayOfMonth in 1..25) return Occasion(Festival.CHRISTMAS, "christmas-$y")
        if (date.monthValue == 12 && date.dayOfMonth >= 30) return Occasion(Festival.NEW_YEAR, "newyear-${y + 1}")
        if (date.monthValue == 1 && date.dayOfMonth <= 2) return Occasion(Festival.NEW_YEAR, "newyear-$y")
        eid(date)?.let { return it }
        puja(date)?.let { return it }
        return null
    }

    private fun eid(date: LocalDate): Occasion? = runCatching {
        val hy = HijrahDate.from(date).get(ChronoField.YEAR)
        for (year in hy - 1..hy + 1) {
            for ((month, day, name) in listOf(Triple(10, 1, "fitr"), Triple(12, 10, "adha"))) {
                val d = runCatching { LocalDate.from(HijrahChronology.INSTANCE.date(year, month, day)) }.getOrNull() ?: continue
                if (!date.isBefore(d.minusDays(1)) && !date.isAfter(d.plusDays(3))) return@runCatching Occasion(Festival.EID, "eid-$name-$year")
            }
        }
        null
    }.getOrNull()

    private fun puja(date: LocalDate): Occasion? {
        val mahalaya = mahalaya(date.year) ?: return null
        // Shashthi is five or six days after the new moon, Dashami ten or eleven
        return if (!date.isBefore(mahalaya.plusDays(5)) && !date.isAfter(mahalaya.plusDays(11))) Occasion(Festival.PUJA, "puja-${date.year}") else null
    }

    /** Mahalaya: the new moon (in Bangladesh time) between 17 September and 16 October. */
    fun mahalaya(year: Int): LocalDate? {
        val from = LocalDate.of(year, 9, 17); val to = LocalDate.of(year, 10, 16)
        val k0 = floor((year + (from.dayOfYear - 1) / 365.25 - 2000) * 12.3685).toInt()
        for (k in k0 - 1..k0 + 2) {
            val d = newMoon(k)
            if (!d.isBefore(from) && !d.isAfter(to)) return d
        }
        return null
    }

    /** Date (UTC+6) of new moon number [k] since January 2000 — Meeus, Astronomical Algorithms ch. 49 (main terms). */
    fun newMoon(k: Int): LocalDate {
        val t = k / 1236.85
        var jde = 2451550.09766 + 29.530588861 * k + 0.00015437 * t * t
        val e = 1 - 0.002516 * t
        val m = Math.toRadians(2.5534 + 29.10535670 * k)
        val mp = Math.toRadians(201.5643 + 385.81693528 * k)
        val f = Math.toRadians(160.7108 + 390.67050284 * k)
        val om = Math.toRadians(124.7746 - 1.56375588 * k)
        jde += -0.40720 * sin(mp) + 0.17241 * e * sin(m) + 0.01608 * sin(2 * mp) + 0.01039 * sin(2 * f) +
            0.00739 * e * sin(mp - m) - 0.00514 * e * sin(mp + m) + 0.00208 * e * e * sin(2 * m) -
            0.00111 * sin(mp - 2 * f) - 0.00057 * sin(mp + 2 * f) + 0.00056 * e * sin(2 * mp + m) -
            0.00042 * sin(3 * mp) + 0.00042 * e * sin(m + 2 * f) + 0.00038 * e * sin(m - 2 * f) -
            0.00024 * e * sin(2 * mp - m) - 0.00017 * sin(om)
        // JDE ≈ JD (a minute apart): days since 1970-01-01, then Bangladesh time
        val epochSeconds = ((jde - 2440587.5) * 86400).roundToLong()
        return java.time.Instant.ofEpochSecond(epochSeconds).atOffset(ZoneOffset.ofHours(6)).toLocalDate()
    }
}

/**
 * Switches amend into a festival's theme (and launcher icon) while it lasts, then back to the
 * theme you had. If you pick another theme during a festival, amend leaves your choice alone.
 */
object Festivals {
    private fun prefs(c: Context) = c.getSharedPreferences("amend_festivals", Context.MODE_PRIVATE)

    fun isEnabled(c: Context) = prefs(c).getBoolean("enabled", true)

    fun setEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("enabled", on).apply()
        apply(c)
        runCatching { DynamicIcon.update(c) }
    }

    /** The festival on today, if celebrating is switched on. */
    fun now(c: Context, date: LocalDate = LocalDate.now()): Festival? =
        if (isEnabled(c)) FestivalCalendar.at(date)?.festival else null

    /** Call when amend starts or comes back to the screen. Cheap. */
    fun apply(c: Context, date: LocalDate = LocalDate.now()) {
        val p = prefs(c)
        val occasion = if (isEnabled(c)) FestivalCalendar.at(date) else null
        val active = p.getString("activeKey", null)
        if (occasion != null) {
            if (p.getString("appliedKey", null) == occasion.key) return // already done (or the user changed it since)
            val before = if (active != null) p.getString("before", AppThemes.current.id) else AppThemes.current.id
            AppThemes.select(c, occasion.festival.themeId)
            p.edit().putString("appliedKey", occasion.key).putString("activeKey", occasion.key)
                .putString("theme", occasion.festival.themeId).putString("before", before).apply()
        } else if (active != null) {
            // the festival is over: go back, unless the user picked something else meanwhile
            if (AppThemes.current.id == p.getString("theme", null)) AppThemes.select(c, p.getString("before", "forest") ?: "forest")
            p.edit().remove("activeKey").remove("theme").remove("before").apply()
        }
    }
}
