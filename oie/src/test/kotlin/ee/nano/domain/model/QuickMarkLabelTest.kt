package ee.nano.domain.model

import ee.nano.domain.enum.TimeSlot
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class QuickMarkLabelTest {

    private fun mark(slot: TimeSlot, hour: Int? = null, icon: String = "🤧") =
        QuickMark(date = "2026-05-03", timeSlot = slot, hour = hour, icon = icon)

    @Test
    fun `an hourly mark shows its hour in both languages`() {
        assertEquals("🤧 Tund 14:00", mark(TimeSlot.HOURLY, 14).label(AppLanguage.ET))
        assertEquals("🤧 Hour 14:00", mark(TimeSlot.HOURLY, 14).label(AppLanguage.EN))
        assertEquals("🤧 Tund 09:00", mark(TimeSlot.HOURLY, 9).label(AppLanguage.ET))
        assertEquals("🤧 Tund 00:00", mark(TimeSlot.HOURLY, 0).label(AppLanguage.ET))
        assertEquals("🤧 Tund 23:00", mark(TimeSlot.HOURLY, 23).label(AppLanguage.ET))
    }

    @Test
    fun `two hourly marks with the same icon read differently`() {
        assertNotEquals(mark(TimeSlot.HOURLY, 9).label(AppLanguage.ET), mark(TimeSlot.HOURLY, 14).label(AppLanguage.ET))
    }

    @Test
    fun `a missing or impossible hour is left out`() {
        assertEquals("🤧 Tund", mark(TimeSlot.HOURLY, null).label(AppLanguage.ET))
        assertEquals("🤧 Tund", mark(TimeSlot.HOURLY, 24).label(AppLanguage.ET))
        assertEquals("🤧 Tund", mark(TimeSlot.HOURLY, -1).label(AppLanguage.ET))
    }

    @Test
    fun `a named slot ignores a stale hour`() {
        assertEquals("🤧 Hommik", mark(TimeSlot.MORNING, 14).label(AppLanguage.ET))
        assertEquals("😴 Full day", mark(TimeSlot.FULL_DAY, icon = "😴").label(AppLanguage.EN))
    }
}
