package ee.nano.ui.diary

import ee.nano.domain.enum.PollenStation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlinx.datetime.YearMonth

class CalendarSessionTest {

    private var reloads = 0
    private val session = CalendarSession(today = { "2026-05-15" }, station = PollenStation.TARTU, reloadCalendar = { reloads++ })

    @Test
    fun `it starts on self and the month of the injected day without loading`() {
        val fresh = CalendarSession(today = { "1999-02-28" }, station = PollenStation.TARTU, reloadCalendar = { reloads++ })

        assertNull(fresh.activeTargetUid)
        assertEquals(1999 to 2, fresh.currentYear to fresh.currentMonth)
        assertEquals(0, reloads)
    }

    @Test
    fun `navigating more than a year away lands in the right year both ways`() {
        session.navigateMonth(13)
        assertEquals("2027-06", session.shownMonth().key)

        session.navigateMonth(-26)
        assertEquals("2025-04", session.shownMonth().key)
        assertEquals(2, reloads)
    }

    @Test
    fun `the shown month spans its real first and last day`() {
        session.navigateToMonth(2026, 2)
        assertEquals("2026-02-01" to "2026-02-28", session.shownMonth().let { it.start to it.end })
        session.navigateToMonth(2028, 2)
        assertEquals("2028-02-29", session.shownMonth().end)
        session.navigateToMonth(2026, 4)
        assertEquals("2026-04-30", session.shownMonth().end)
        session.navigateToMonth(2026, 12)
        assertEquals("2026-12-31", session.shownMonth().end)
    }

    @Test
    fun `the shown month is a snapshot that a later switch does not change`() {
        session.setActiveTarget("child", "Mia") {}
        val shown = session.shownMonth()

        session.navigateMonth(1)
        session.setActiveTarget(null, null) {}

        assertEquals(ShownMonth(YearMonth(2026, 5), "child", PollenStation.TARTU), shown)
        assertEquals(ShownMonth(YearMonth(2026, 6), null, PollenStation.TARTU), session.shownMonth())
    }

    @Test
    fun `a city change reloads and is part of the shown month, the same city again does nothing`() {
        val before = session.shownMonth()

        session.setStation(PollenStation.TARTU)
        assertEquals("the same city does not reload", 0, reloads)

        session.setStation(PollenStation.TALLINN)
        assertEquals(1, reloads)
        assertEquals(PollenStation.TARTU, before.station)
        assertEquals(PollenStation.TALLINN to "2026-05", session.shownMonth().pollenKey)
        assertEquals("the month queries keep the bare month key", "2026-05", session.shownMonth().key)
    }

    @Test
    fun `navigating wraps the year both ways and reloads each time`() {
        session.navigateToMonth(2026, 12)
        session.navigateMonth(1)
        assertEquals("2027-01", session.shownMonth().key)

        session.navigateMonth(-1)
        session.navigateMonth(-12)
        assertEquals("2025-12", session.shownMonth().key)
        assertEquals(4, reloads)
    }

    @Test
    fun `a month-end day change moves a session on the old month into the new one and reloads`() {
        session.navigateToMonth(2026, 5)
        session.dayChanged("2026-05-31", "2026-06-01")
        assertEquals("2026-06", session.shownMonth().key)

        session.navigateToMonth(2026, 12)
        session.dayChanged("2026-12-31", "2027-01-01")
        assertEquals("2027-01", session.shownMonth().key)
        assertEquals(4, reloads)
    }

    @Test
    fun `a day change leaves a session on another month there but still reloads`() {
        session.navigateToMonth(2026, 3)
        session.dayChanged("2026-05-31", "2026-06-01")
        assertEquals("2026-03", session.shownMonth().key)

        session.navigateToMonth(2026, 5)
        session.dayChanged("2026-05-14", "2026-05-15")
        assertEquals("2026-05", session.shownMonth().key)
        assertEquals(4, reloads)
    }

    @Test
    fun `a month outside 1 to 12 is clamped`() {
        session.navigateToMonth(2026, 0)
        assertEquals("2026-01", session.shownMonth().key)
        session.navigateToMonth(2026, 13)
        assertEquals("2026-12", session.shownMonth().key)
    }

    @Test
    fun `switching the person runs the person hook first, a renamed person reloads without it, and no change does nothing`() {
        val order = mutableListOf<String>()
        lateinit var tracked: CalendarSession
        tracked = CalendarSession(
            today = { "2026-05-15" },
            station = PollenStation.TARTU,
            reloadCalendar = { order += "reload for ${tracked.activeTargetUid}" }
        )
        val hook = { order += "person changed from ${tracked.activeTargetUid}" }

        tracked.setActiveTarget("child", "Mia", hook)
        tracked.setActiveTarget("child", "Mia", hook)
        tracked.setActiveTarget("child", "Mia L.", hook)

        assertEquals(listOf("person changed from null", "reload for child", "reload for child"), order)
        assertEquals("child" to "Mia L.", tracked.activeTargetUid to tracked.activeTargetName)
        assertEquals("child", tracked.activeTargetUidFlow.value)
    }

    @Test
    fun `switching to another person with the same name runs the person hook`() {
        var hooks = 0
        session.setActiveTarget("a", "Mia") { hooks++ }
        session.setActiveTarget("b", "Mia") { hooks++ }

        assertEquals(2, hooks)
        assertEquals("b", session.activeTargetUid)
        assertEquals(2, reloads)
    }
}
