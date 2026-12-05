package app.amend.messenger

import app.amend.messenger.util.Festival
import app.amend.messenger.util.FestivalCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class FestivalCalendarTest {
    private fun at(y: Int, m: Int, d: Int) = FestivalCalendar.at(LocalDate.of(y, m, d))?.festival

    @Test fun christmasUntilThe25th() {
        assertEquals(Festival.CHRISTMAS, at(2026, 12, 1))
        assertEquals(Festival.CHRISTMAS, at(2026, 12, 25))
        assertNull(at(2026, 12, 26))
        assertNull(at(2026, 11, 30))
    }

    @Test fun newYearAcrossTheYearEnd() {
        assertEquals(Festival.NEW_YEAR, at(2026, 12, 31))
        assertEquals(Festival.NEW_YEAR, at(2027, 1, 2))
        assertNull(at(2027, 1, 3))
        // one occasion, one key, on both sides of midnight
        assertEquals(FestivalCalendar.at(LocalDate.of(2026, 12, 31))?.key, FestivalCalendar.at(LocalDate.of(2027, 1, 1))?.key)
    }

    @Test fun eidFromTheHijriCalendar() {
        // Eid al-Fitr 1448 ≈ 9 March 2027, Eid al-Adha 1448 ≈ 16 May 2027 (Umm al-Qura)
        assertEquals(Festival.EID, at(2027, 3, 9))
        assertEquals(Festival.EID, at(2027, 3, 10)) // a day later in Bangladesh
        assertEquals(Festival.EID, at(2027, 5, 17))
        assertNull(at(2027, 4, 1))
    }

    @Test fun durgaPujaFromTheNewMoon() {
        // published dates: 2025 Shashthi 28 Sep – Dashami 2 Oct; 2026 16–21 Oct; 2027 5–9/10 Oct; 2028 24–27 Sep
        assertEquals(Festival.PUJA, at(2025, 9, 28))
        assertEquals(Festival.PUJA, at(2025, 10, 2))
        assertEquals(Festival.PUJA, at(2026, 10, 16))
        assertEquals(Festival.PUJA, at(2026, 10, 21))
        assertEquals(Festival.PUJA, at(2027, 10, 5))
        assertEquals(Festival.PUJA, at(2027, 10, 10))
        assertEquals(Festival.PUJA, at(2028, 9, 24))
        assertEquals(Festival.PUJA, at(2028, 9, 27))
        assertNull(at(2027, 10, 20))
    }
}
