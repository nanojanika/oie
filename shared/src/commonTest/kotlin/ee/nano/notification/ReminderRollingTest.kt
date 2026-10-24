package ee.nano.notification

import ee.nano.domain.model.MedicationEntry
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReminderRollingTest {

    private val course = MedicationEntry(
        id = 7,
        medicationId = 1,
        startDate = "2026-06-01",
        endDate = null,
        reminderEnabled = true,
        reminderTime = "08:00",
    )

    private fun advanceFrom(now: Long, entry: MedicationEntry = course): (Long) -> Long? =
        { previous -> ReminderPlanning.nextValidOccurrenceAfterTrigger(entry, previous, now) }

    @Test
    fun `an occurrence the system was given counts as delivered and the alarm moves on`() = runTest {
        var asked = 0
        val settled = ReminderRolling.settle(D10_0800, setOf(D10_0800, D11_0800), D10_0830, advanceFrom(D10_0830)) { _, _ ->
            asked++
            OccurrenceVerdict.SHOW
        }
        assertEquals(SettledCourse(next = D11_0800, lastFired = D10_0800, fireNow = null, stopped = false), settled)
        assertEquals(0, asked, "a delivered showing is not judged again")
    }

    @Test
    fun `a missed occurrence within the grace hour fires now, as Android's late alarm`() = runTest {
        val settled = ReminderRolling.settle(D10_0800, emptySet(), D10_0830, advanceFrom(D10_0830)) { trigger, firesNow ->
            assertEquals(D10_0800, trigger)
            assertTrue(firesNow)
            OccurrenceVerdict.SHOW
        }
        assertEquals(SettledCourse(next = D11_0800, lastFired = D10_0800, fireNow = D10_0800, stopped = false), settled)
    }

    @Test
    fun `a missed occurrence older than the grace hour is recorded but not shown`() = runTest {
        val settled = ReminderRolling.settle(D10_0800, emptySet(), D10_0930, advanceFrom(D10_0930)) { _, firesNow ->
            assertFalse(firesNow)
            OccurrenceVerdict.SHOW
        }
        assertEquals(SettledCourse(next = D11_0800, lastFired = D10_0800, fireNow = null, stopped = false), settled)
    }

    @Test
    fun `a silent day still advances and a stop ends the alarm`() = runTest {
        val skipped = ReminderRolling.settle(D10_0800, emptySet(), D10_0830, advanceFrom(D10_0830)) { _, _ -> OccurrenceVerdict.SKIP }
        assertEquals(SettledCourse(next = D11_0800, lastFired = D10_0800, fireNow = null, stopped = false), skipped)

        val stopped = ReminderRolling.settle(D10_0800, emptySet(), D10_0830, advanceFrom(D10_0830)) { _, _ -> OccurrenceVerdict.STOP }
        assertEquals(SettledCourse(next = null, lastFired = D10_0800, fireNow = null, stopped = true), stopped)
    }

    @Test
    fun `a future alarm is left as it is`() = runTest {
        val settled = ReminderRolling.settle(D10_0800, setOf(D10_0800), D10_0700, advanceFrom(D10_0700)) { _, _ -> error("not judged") }
        assertEquals(SettledCourse(next = D10_0800, lastFired = null, fireNow = null, stopped = false), settled)
    }

    @Test
    fun `after days away the newest delivered showing is the one the fire log keeps`() = runTest {
        val settled = ReminderRolling.settle(D10_0800, setOf(D10_0800, D11_0800, D12_0800), D12_0900, advanceFrom(D12_0900)) { _, _ ->
            OccurrenceVerdict.SHOW
        }
        assertEquals(D12_0800, settled.lastFired)
        assertEquals(D13_0800, settled.next)
        assertNull(settled.fireNow)
        assertEquals(D12_0800, ReminderRolling.lastDelivered(listOf(D10_0800, D12_0800, D13_0800), D12_0900))
        assertNull(ReminderRolling.lastDelivered(listOf(D13_0800), D12_0900))
    }

    @Test
    fun `upcoming lists the showings day by day, skipping silent days and ending at a stop or the course end`() = runTest {
        val now = D10_0700
        val daily = ReminderRolling.upcoming(D10_0800, 3, advanceFrom(now)) { OccurrenceVerdict.SHOW }
        assertEquals(listOf(D10_0800, D11_0800, D12_0800), daily)

        val takenOn11th = ReminderRolling.upcoming(D10_0800, 3, advanceFrom(now)) { trigger ->
            if (trigger == D11_0800) OccurrenceVerdict.SKIP else OccurrenceVerdict.SHOW
        }
        assertEquals(listOf(D10_0800, D12_0800, D13_0800), takenOn11th)

        val completedOn12th = ReminderRolling.upcoming(D10_0800, 10, advanceFrom(now)) { trigger ->
            if (trigger == D12_0800) OccurrenceVerdict.STOP else OccurrenceVerdict.SHOW
        }
        assertEquals(listOf(D10_0800, D11_0800), completedOn12th)

        val endsOn11th = course.copy(endDate = "2026-06-11")
        assertEquals(listOf(D10_0800, D11_0800), ReminderRolling.upcoming(D10_0800, 10, advanceFrom(now, endsOn11th)) { OccurrenceVerdict.SHOW })
        assertEquals(emptyList(), ReminderRolling.upcoming(null, 10, advanceFrom(now)) { OccurrenceVerdict.SHOW })
    }

    @Test
    fun `the window keeps the nearest sixty across courses, soonest first, each identifier once`() {
        val first = (0 until 40).map { WindowCandidate(D10_0800 + it * DAY, "a.$it", "a") }
        val second = (0 until 40).map { WindowCandidate(D10_0800 + it * DAY + MINUTE, "b.$it", "b") }
        val window = ReminderRolling.selectWindow(second + first)
        assertEquals(ReminderRolling.WINDOW_LIMIT, window.size)
        assertEquals(window.sortedBy { it.triggerMillis }, window)
        assertEquals(listOf("a.0", "b.0", "a.1", "b.1"), window.take(4).map { it.identifier })
        assertEquals(30, window.count { it.value == "a" })
        assertEquals("b.29", window.last().identifier)

        val duplicated = listOf(WindowCandidate(D11_0800, "x", 1), WindowCandidate(D10_0800, "x", 2), WindowCandidate(D12_0800, "y", 3))
        assertEquals(listOf(2, 3), ReminderRolling.selectWindow(duplicated).map { it.value })
        assertEquals(emptyList(), ReminderRolling.selectWindow(duplicated, limit = 0))
    }

    @Test
    fun `request identifiers carry the Android alarm identity and the dose day`() {
        val alarm = ReminderAlarmIdentity.id(null, 1, ReminderAlarmIdentity.Purpose.ALARM)
        val snooze = ReminderAlarmIdentity.id(null, 1, ReminderAlarmIdentity.Purpose.SNOOZE)
        assertEquals("ee.nano.reminder.-132625306.2026-06-10", ReminderRolling.occurrenceRequestId(alarm, "2026-06-10"))
        assertEquals("ee.nano.reminder.-738607730", ReminderRolling.snoozeRequestId(snooze))
        assertTrue(ReminderRolling.belongsToCourse("ee.nano.reminder.-132625306.2026-06-11", alarm, snooze))
        assertTrue(ReminderRolling.belongsToCourse("ee.nano.reminder.-738607730", alarm, snooze))
        assertFalse(ReminderRolling.belongsToCourse("ee.nano.reminder.-1326253060.2026-06-11", alarm, snooze), "another course whose identity starts alike")
        assertTrue(ReminderRolling.isReminderRequest("ee.nano.reminder.-738607730"))
        assertFalse(ReminderRolling.isReminderRequest("system-12"), "a system message (IosSystemNotificationPlatform) is never touched")
    }

    private companion object {
        const val MINUTE = 60_000L
        const val DAY = 86_400_000L
        const val D10_0700 = 1781064000000L
        const val D10_0800 = 1781067600000L
        const val D10_0830 = 1781069400000L
        const val D10_0930 = 1781073000000L
        const val D11_0800 = 1781154000000L
        const val D12_0800 = 1781240400000L
        const val D12_0900 = D12_0800 + 60 * MINUTE
        const val D13_0800 = 1781326800000L
    }
}
