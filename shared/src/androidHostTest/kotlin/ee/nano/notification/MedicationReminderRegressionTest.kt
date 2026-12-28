package ee.nano.notification

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.ui.diary.reminderEnabledForSave
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

class MedicationReminderRegressionTest {

    @Test
    fun `reminder enabled for save keeps a requested reminder unless the course is past`() {
        assertTrue(reminderEnabledForSave(requested = true, isPastCourse = false))
        assertFalse(reminderEnabledForSave(requested = false, isPastCourse = false))
        assertFalse(reminderEnabledForSave(requested = true, isPastCourse = true))
    }

    @Test
    fun `boot completion waits for reminder restoration`() = runTest {
        val restorationGate = CompletableDeferred<Unit>()
        var receiverFinished = false
        val job = launch {
            completeBootRescheduling(
                reschedule = { restorationGate.await() },
                onFailure = { throw AssertionError("Unexpected failure", it) },
                finish = { receiverFinished = true }
            )
        }

        yield()
        assertFalse(receiverFinished)

        restorationGate.complete(Unit)
        job.join()
        assertTrue(receiverFinished)
    }

    @Test
    fun `boot completion is released when restoration fails`() = runTest {
        val failure = IllegalStateException("Room unavailable")
        var reportedFailure: Throwable? = null
        var receiverFinished = false

        completeBootRescheduling(
            reschedule = { throw failure },
            onFailure = { reportedFailure = it },
            finish = { receiverFinished = true }
        )

        assertEquals(failure, reportedFailure)
        assertTrue(receiverFinished)
    }

    @Test
    fun `notification taken completion waits for shared write`() = runTest {
        val writeGate = CompletableDeferred<Unit>()
        var receiverFinished = false
        val job = launch {
            completeTakenAction(
                work = { writeGate.await() },
                onFailure = { throw AssertionError("Unexpected failure", it) },
                finish = { receiverFinished = true }
            )
        }

        yield()
        assertFalse(receiverFinished)

        writeGate.complete(Unit)
        job.join()
        assertTrue(receiverFinished)
    }

    @Test
    fun `notification taken completion is released when shared write fails`() = runTest {
        val failure = IllegalStateException("Firestore unavailable")
        var reportedFailure: Throwable? = null
        var receiverFinished = false

        completeTakenAction(
            work = { throw failure },
            onFailure = { reportedFailure = it },
            finish = { receiverFinished = true }
        )

        assertEquals(failure, reportedFailure)
        assertTrue(receiverFinished)
    }

    @Test
    fun `a cancelled taken action finishes the broadcast without reporting a failure`() = runTest {
        var reportedFailure: Throwable? = null
        var receiverFinished = false
        val job = launch {
            completeTakenAction(
                work = { awaitCancellation() },
                onFailure = { reportedFailure = it },
                finish = { receiverFinished = true }
            )
        }
        yield()

        job.cancelAndJoin()

        assertNull(reportedFailure)
        assertTrue(receiverFinished)
    }

    @Test
    fun `a taken action that times out inside its work is reported as a failure`() = runTest {
        var reportedFailure: Throwable? = null
        var receiverFinished = false

        completeTakenAction(
            work = { withTimeout(10.milliseconds) { awaitCancellation() } },
            onFailure = { reportedFailure = it },
            finish = { receiverFinished = true }
        )

        assertTrue(reportedFailure is TimeoutCancellationException)
        assertTrue(receiverFinished)
    }

    @Test
    fun `a reminder turned off since the alarm was set stays silent and stops`() {
        val off = entry(startDate = "2026-08-01").copy(reminderEnabled = false)
        assertEquals(
            ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = false),
            decideReminderDelivery(ReminderValidation.Available(off, takenToday = false), isSnooze = false, today = "2026-08-11")
        )
        assertEquals(
            ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = false),
            decideReminderDelivery(ReminderValidation.Available(off, takenToday = false), isSnooze = true, today = "2026-08-11")
        )
    }

    @Test
    fun `validation failure and missing local row deliver payload and preserve recurrence`() {
        assertEquals(
            ReminderDeliveryDecision(displayNotification = true, advanceRecurrence = true),
            decideReminderDelivery(ReminderValidation.Unavailable, isSnooze = false, today = "2026-08-11")
        )
        assertEquals(
            ReminderDeliveryDecision(displayNotification = true, advanceRecurrence = true),
            decideReminderDelivery(
                ReminderValidation.Available(entry = null, takenToday = false),
                isSnooze = false,
                today = "2026-08-11"
            )
        )
    }

    @Test
    fun `a removed person's alarm and snooze stay silent and stop`() {
        listOf(false, true).forEach { isSnooze ->
            assertEquals(
                ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = false),
                decideReminderDelivery(ReminderValidation.PersonRemoved, isSnooze, today = "2026-08-11")
            )
        }
    }

    @Test
    fun `taken and invalid dates suppress while preserving or ending recurrence`() {
        val dueEntry = entry(startDate = "2026-08-01")
        val taken = decideReminderDelivery(
            ReminderValidation.Available(dueEntry, takenToday = true),
            isSnooze = false,
            today = "2026-08-11"
        )
        assertFalse(taken.displayNotification)
        assertTrue(taken.advanceRecurrence)

        val offCadence = decideReminderDelivery(
            ReminderValidation.Available(entry(startDate = "2026-08-10", interval = 2), takenToday = false),
            isSnooze = false,
            today = "2026-08-11"
        )
        assertFalse(offCadence.displayNotification)
        assertTrue(offCadence.advanceRecurrence)

        val beforeStart = decideReminderDelivery(
            ReminderValidation.Available(entry(startDate = "2026-08-15"), takenToday = false),
            isSnooze = false,
            today = "2026-08-11"
        )
        assertFalse(beforeStart.displayNotification)
        assertTrue(beforeStart.advanceRecurrence)

        val ended = decideReminderDelivery(
            ReminderValidation.Available(entry(startDate = "2026-08-01", endDate = "2026-08-10"), false),
            isSnooze = false,
            today = "2026-08-11"
        )
        assertFalse(ended.displayNotification)
        assertFalse(ended.advanceRecurrence)

        val completed = decideReminderDelivery(
            ReminderValidation.Available(entry(startDate = "2026-08-01", status = MedicationStatus.COMPLETED), false),
            isSnooze = false,
            today = "2026-08-11"
        )
        assertFalse(completed.displayNotification)
        assertFalse(completed.advanceRecurrence)
    }

    @Test
    fun `snooze keeps existing taken behavior without advancing normal recurrence`() {
        val untaken = decideReminderDelivery(
            ReminderValidation.Available(entry(startDate = "2026-08-01"), false),
            isSnooze = true,
            today = "2026-08-11"
        )
        assertTrue(untaken.displayNotification)
        assertFalse(untaken.advanceRecurrence)

        val taken = decideReminderDelivery(
            ReminderValidation.Available(entry(startDate = "2026-08-01"), true),
            isSnooze = true,
            today = "2026-08-11"
        )
        assertFalse(taken.displayNotification)
        assertFalse(taken.advanceRecurrence)
    }

    @Test
    fun `a snooze stays silent after its dose day or on a day the course has no dose`() {
        val silent = ReminderDeliveryDecision(displayNotification = false, advanceRecurrence = false)
        val due = ReminderValidation.Available(entry(startDate = "2026-08-01"), takenToday = false)
        assertEquals(silent, decideReminderDelivery(due, isSnooze = true, today = "2026-08-12", doseDay = "2026-08-11"))
        assertEquals(silent, decideReminderDelivery(ReminderValidation.Unavailable, isSnooze = true, today = "2026-08-12", doseDay = "2026-08-11"))
        assertEquals(
            ReminderDeliveryDecision(displayNotification = true, advanceRecurrence = false),
            decideReminderDelivery(ReminderValidation.Unavailable, isSnooze = true, today = "2026-08-11", doseDay = "2026-08-11")
        )
        listOf(
            entry(startDate = "2026-08-10", interval = 2),
            entry(startDate = "2026-08-15"),
            entry(startDate = "2026-08-01", endDate = "2026-08-10"),
            entry(startDate = "2026-08-01", status = MedicationStatus.COMPLETED)
        ).forEach { course ->
            assertEquals(
                silent,
                decideReminderDelivery(ReminderValidation.Available(course, takenToday = false), isSnooze = true, today = "2026-08-11")
            )
        }
        assertEquals(
            ReminderDeliveryDecision(displayNotification = true, advanceRecurrence = false),
            decideReminderDelivery(ReminderValidation.Available(null, takenToday = false), isSnooze = true, today = "2026-08-11")
        )
    }

    @Test
    fun `self child and dependent identities do not collide`() {
        val self = MedicationReminderIdentity.id(null, 42L, MedicationReminderIdentity.Purpose.ALARM)
        val child = MedicationReminderIdentity.id("child-uid", 42L, MedicationReminderIdentity.Purpose.ALARM)
        val dependent = MedicationReminderIdentity.id("dependent-id", 42L, MedicationReminderIdentity.Purpose.ALARM)
        assertNotEquals(self, child)
        assertNotEquals(self, dependent)
        assertNotEquals(child, dependent)
        assertNotEquals(
            child,
            MedicationReminderIdentity.id("child-uid", 42L, MedicationReminderIdentity.Purpose.SNOOZE)
        )
        assertEquals(
            child,
            MedicationReminderIdentity.id("child-uid", 42L, MedicationReminderIdentity.Purpose.ALARM)
        )
    }

    private fun entry(
        startDate: String,
        endDate: String? = null,
        type: ReminderType = ReminderType.DAYS,
        interval: Int = 1,
        weekdays: String = "",
        reminderTime: String = "08:00",
        status: MedicationStatus = MedicationStatus.ACTIVE
    ) = MedicationEntry(
        id = 42L,
        medicationId = 7L,
        startDate = startDate,
        endDate = endDate,
        status = status,
        reminderEnabled = true,
        reminderType = type,
        reminderIntervalDays = interval,
        reminderWeekdays = weekdays,
        reminderTime = reminderTime
    )
}
