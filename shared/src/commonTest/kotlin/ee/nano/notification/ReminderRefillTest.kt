package ee.nano.notification

import ee.nano.domain.model.MedicationEntry
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ReminderRefillTest {

    private val course = MedicationEntry(
        id = 7,
        medicationId = 1,
        startDate = "2026-06-01",
        endDate = null,
        reminderEnabled = true,
        reminderTime = "08:00",
    )

    private fun advanceFrom(now: Long): (Long) -> Long? =
        { previous -> ReminderPlanning.nextValidOccurrenceAfterTrigger(course, previous, now) }

    @Test
    fun `a course's showings are the missed one now under today and the coming days each under its own day`() = runTest {
        val alarm = ReminderAlarmIdentity.id(null, 7, ReminderAlarmIdentity.Purpose.ALARM)
        val settled = SettledCourse(next = D11_0800, lastFired = D10_0800, fireNow = D10_0800, stopped = false)
        val judged = mutableListOf<Pair<Long, String>>()
        val showings = settled.windowShowings(
            D10_0830,
            alarm,
            advanceFrom(D10_0830).limitedTo(D13_0800),
            verdict = { trigger, day ->
                judged += trigger to day
                if (trigger == D12_0800) OccurrenceVerdict.SKIP else OccurrenceVerdict.SHOW
            },
            showing = { trigger, day -> "$trigger@$day" },
        )
        assertEquals(
            listOf(
                WindowCandidate(D10_0830, ReminderRolling.occurrenceRequestId(alarm, "2026-06-10"), "$D10_0800@2026-06-10"),
                WindowCandidate(D11_0800, ReminderRolling.occurrenceRequestId(alarm, "2026-06-11"), "$D11_0800@2026-06-11"),
                WindowCandidate(D13_0800, ReminderRolling.occurrenceRequestId(alarm, "2026-06-13"), "$D13_0800@2026-06-13"),
            ),
            showings,
        )
        assertEquals(listOf(D11_0800 to "2026-06-11", D12_0800 to "2026-06-12", D13_0800 to "2026-06-13"), judged, "each day is judged on itself")
    }

    @Test
    fun `a stopped course shows only its missed occurrence and one without either shows nothing`() = runTest {
        val alarm = ReminderAlarmIdentity.id(null, 7, ReminderAlarmIdentity.Purpose.ALARM)
        val stopped = SettledCourse(next = D11_0800, lastFired = D10_0800, fireNow = D10_0800, stopped = true)
        val showings = stopped.windowShowings(
            D10_0830,
            alarm,
            advanceFrom(D10_0830),
            verdict = { _, _ -> error("a stopped alarm has no coming days") },
            showing = { trigger, _ -> trigger },
        )
        assertEquals(listOf(WindowCandidate(D10_0830, ReminderRolling.occurrenceRequestId(alarm, "2026-06-10"), D10_0800)), showings)

        val idle = SettledCourse(next = null, lastFired = null, fireNow = null, stopped = false)
        assertEquals(
            emptyList(),
            idle.windowShowings(D10_0830, alarm, advanceFrom(D10_0830), verdict = { _, _ -> OccurrenceVerdict.SHOW }) { trigger, _ -> trigger },
        )
    }

    @Test
    fun `a refill withdraws the reminder requests outside the window but not one firing now or a system message`() {
        val pending = listOf(
            PendingReminder("ee.nano.reminder.1.2026-06-10", immediate = false),
            PendingReminder("ee.nano.reminder.1.2026-06-11", immediate = false),
            PendingReminder("ee.nano.reminder.2", immediate = true),
            PendingReminder("system-12", immediate = false),
        )
        assertEquals(
            listOf("ee.nano.reminder.1.2026-06-10"),
            ReminderRefill.withdrawnRequests(pending, keep = setOf("ee.nano.reminder.1.2026-06-11")),
        )
    }

    @Test
    fun `only the newest shown reminder of each course stays`() {
        val shown = listOf(
            DeliveredShowing("a.1", "self|1", 100.0),
            DeliveredShowing("a.3", "self|1", 300.0),
            DeliveredShowing("a.2", "self|1", 200.0),
            DeliveredShowing("b.1", "child|1", 150.0),
        )
        assertEquals(listOf("a.2", "a.1"), ReminderRefill.supersededShowings(shown))
        assertEquals(emptyList(), ReminderRefill.supersededShowings(emptyList()))
    }

    private fun ((Long) -> Long?).limitedTo(last: Long): (Long) -> Long? = { previous -> this(previous)?.takeIf { it <= last } }

    private companion object {
        const val D10_0800 = 1781067600000L
        const val D10_0830 = 1781069400000L
        const val D11_0800 = 1781154000000L
        const val D12_0800 = 1781240400000L
        const val D13_0800 = 1781326800000L
    }
}
