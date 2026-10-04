package ee.nano.ui.diary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class CalendarSessionTest {

    private var reloads = 0
    private val session = CalendarSession(reloadCalendar = { reloads++ })

    @Test
    fun `it starts on self and the current month without loading`() {
        val now = LocalDate.now()

        assertNull(session.activeTargetUid)
        assertEquals(now.year to now.monthValue, session.currentYear to session.currentMonth)
        assertEquals(0, reloads)
    }

    @Test
    fun `navigating wraps the year both ways and reloads each time`() {
        session.navigateToMonth(2026, 12)
        session.navigateMonth(1)
        assertEquals("2027-01", session.monthKey)

        session.navigateMonth(-1)
        session.navigateMonth(-12)
        assertEquals("2025-12", session.monthKey)
        assertEquals(4, reloads)
    }

    @Test
    fun `a month outside 1 to 12 is clamped`() {
        session.navigateToMonth(2026, 0)
        assertEquals("2026-01", session.monthKey)
        session.navigateToMonth(2026, 13)
        assertEquals("2026-12", session.monthKey)
    }

    @Test
    fun `switching the person runs the person hook first, a renamed person reloads without it, and no change does nothing`() {
        val order = mutableListOf<String>()
        lateinit var tracked: CalendarSession
        tracked = CalendarSession(reloadCalendar = { order += "reload for ${tracked.activeTargetUid}" })
        val hook = { order += "person changed from ${tracked.activeTargetUid}" }

        tracked.setActiveTarget("child", "Mia", hook)
        tracked.setActiveTarget("child", "Mia", hook)
        tracked.setActiveTarget("child", "Mia L.", hook)

        assertEquals(listOf("person changed from null", "reload for child", "reload for child"), order)
        assertEquals("child" to "Mia L.", tracked.activeTargetUid to tracked.activeTargetName)
        assertEquals("child", tracked.activeTargetUidFlow.value)
    }
}
