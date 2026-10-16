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
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class MedicationReminderRegressionTest {

    @Test
    fun `reminder enabled for save keeps a requested reminder unless the course is past`() {
        assertTrue(reminderEnabledForSave(requested = true, isPastCourse = false))
        assertFalse(reminderEnabledForSave(requested = false, isPastCourse = false))
        assertFalse(reminderEnabledForSave(requested = true, isPastCourse = true))
    }

    @Test
    fun `initial scheduling has 1-hour grace period for missed reminders`() {
        val daily = entry(startDate = "2026-08-01", reminderTime = "09:30")
        
        assertEquals(
            millis("2026-08-12", 9, 30),
            MedicationReminderScheduler.initialValidOccurrence(
                daily,
                millis("2026-08-12", 10, 0)
            )
        )

        assertEquals(
            millis("2026-08-12", 9, 30),
            MedicationReminderScheduler.initialValidOccurrence(
                daily,
                millis("2026-08-12", 10, 29)
            )
        )

        assertEquals(
            millis("2026-08-13", 9, 30),
            MedicationReminderScheduler.initialValidOccurrence(
                daily,
                millis("2026-08-12", 10, 31)
            )
        )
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
            work = { withTimeout(10) { awaitCancellation() } },
            onFailure = { reportedFailure = it },
            finish = { receiverFinished = true }
        )

        assertTrue(reportedFailure is TimeoutCancellationException)
        assertTrue(receiverFinished)
    }

    @Test
    fun `initial scheduling waits for future start and DAYS cadence`() {
        val future = entry(startDate = "2026-08-15", reminderTime = "09:30")
        assertEquals(
            millis("2026-08-15", 9, 30),
            MedicationReminderScheduler.nextValidOccurrence(future, millis("2026-08-11", 12, 0))
        )

        val alternateDays = entry(startDate = "2026-08-10", interval = 2, reminderTime = "08:00")
        assertEquals(
            millis("2026-08-12", 8, 0),
            MedicationReminderScheduler.nextValidOccurrence(alternateDays, millis("2026-08-11", 9, 0))
        )
    }

    @Test
    fun `a timestamped start schedules from its Tallinn day, and an unreadable course gets no alarm`() {
        val timestamped = entry(startDate = "2026-08-09T22:30:00Z", interval = 2, reminderTime = "08:00")
        assertEquals(millis("2026-08-12", 8, 0), MedicationReminderScheduler.nextValidOccurrence(timestamped, millis("2026-08-11", 9, 0)))
        assertEquals(millis("2026-08-10", 8, 0), MedicationReminderScheduler.nextValidOccurrence(timestamped, millis("2026-08-09", 9, 0)))

        for (unreadable in listOf(entry(startDate = ""), entry(startDate = "8.6.2026"), entry(startDate = "2026-08-01", endDate = "bad"))) {
            assertNull(MedicationReminderScheduler.nextValidOccurrence(unreadable, millis("2026-08-11", 9, 0)))
        }
    }

    @Test
    fun `initial scheduling accepts a next-minute occurrence for an ongoing course`() {
        val ongoing = entry(
            startDate = "2026-08-01",
            endDate = "2026-08-20",
            reminderTime = "09:30"
        )

        assertEquals(
            millis("2026-08-12", 9, 30),
            MedicationReminderScheduler.initialValidOccurrence(
                ongoing,
                millis("2026-08-12", 9, 29, second = 30)
            )
        )
    }

    @Test
    fun `course ending today accepts one millisecond before its reminder`() {
        val endingToday = entry(
            startDate = "2026-08-01",
            endDate = "2026-08-12",
            reminderTime = "09:30"
        )

        assertEquals(
            millis("2026-08-12", 9, 30),
            MedicationReminderScheduler.initialValidOccurrence(
                endingToday,
                millis("2026-08-12", 9, 29, second = 59, millisecond = 999)
            )
        )
    }

    @Test
    fun `course ending today accepts equal reminder time due to grace period`() {
        val endingToday = entry(
            startDate = "2026-08-01",
            endDate = "2026-08-12",
            reminderTime = "09:30"
        )

        assertEquals(
            millis("2026-08-12", 9, 30),
            MedicationReminderScheduler.initialValidOccurrence(
                endingToday,
                millis("2026-08-12", 9, 30)
            )
        )
        assertNull(
            MedicationReminderScheduler.initialValidOccurrence(
                endingToday,
                millis("2026-08-12", 10, 31)
            )
        )
    }

    @Test
    fun `initial scheduling has no future instant after maximum timestamp`() {
        assertNull(
            MedicationReminderScheduler.initialValidOccurrence(
                entry(startDate = "2026-08-01"),
                Long.MAX_VALUE
            )
        )
    }

    @Test
    fun `recurrence advancement keeps the established exclusive buffer`() {
        val daily = entry(startDate = "2026-08-01", reminderTime = "09:30")
        val firedAt = millis("2026-08-12", 9, 30)

        assertEquals(
            millis("2026-08-13", 9, 30),
            MedicationReminderScheduler.nextValidOccurrenceAfterTrigger(
                daily,
                prevTriggerMillis = firedAt,
                nowMillis = firedAt
            )
        )
    }

    @Test
    fun `weekly and weekday scheduling use valid recurrence dates`() {
        val weekly = entry(startDate = "2026-08-05", type = ReminderType.WEEKLY)
        assertEquals(
            millis("2026-08-12", 8, 0),
            MedicationReminderScheduler.nextValidOccurrence(weekly, millis("2026-08-06", 8, 0))
        )

        val weekdays = entry(
            startDate = "2026-08-01",
            type = ReminderType.WEEKDAYS,
            weekdays = "1,3,5"
        )
        assertEquals(
            millis("2026-08-12", 8, 0),
            MedicationReminderScheduler.nextValidOccurrence(weekdays, millis("2026-08-11", 9, 0))
        )
    }

    @Test
    fun `empty weekday fallback advances safely and monthly clamps a missing day to the month's end`() {
        val emptyWeekdays = entry(startDate = "2026-08-01", type = ReminderType.WEEKDAYS, weekdays = "bad")
        assertEquals(
            millis("2026-08-12", 8, 0),
            MedicationReminderScheduler.nextValidOccurrence(emptyWeekdays, millis("2026-08-11", 9, 0))
        )

        val monthly = entry(
            startDate = "2026-01-31",
            type = ReminderType.MONTHLY,
            interval = 31
        )
        assertEquals(
            millis("2026-04-30", 8, 0),
            MedicationReminderScheduler.nextValidOccurrence(monthly, millis("2026-04-01", 0, 0))
        )
        assertEquals(
            millis("2026-05-31", 8, 0),
            MedicationReminderScheduler.nextValidOccurrence(monthly, millis("2026-05-01", 0, 0))
        )
        assertEquals(
            millis("2026-02-28", 8, 0),
            MedicationReminderScheduler.nextValidOccurrence(monthly, millis("2026-02-01", 0, 0))
        )
    }

    @Test
    fun `ended course has no next occurrence`() {
        val ended = entry(startDate = "2026-08-01", endDate = "2026-08-10")
        assertNull(MedicationReminderScheduler.nextValidOccurrence(ended, millis("2026-08-11", 0, 0)))
    }

    @Test
    fun `DAYS cadence stays anchored across Tallinn daylight saving change`() {
        val alternateDays = entry(startDate = "2026-03-28", interval = 2)
        assertEquals(
            millis("2026-03-30", 8, 0),
            MedicationReminderScheduler.nextValidOccurrence(
                alternateDays,
                millis("2026-03-29", 9, 0)
            )
        )
    }

    @Test
    fun `a reminder time in the daylight saving gap keeps its time on the following days`() {
        val daily = entry(startDate = "2027-03-28", reminderTime = "03:30")
        val gapDay = MedicationReminderScheduler.nextValidOccurrence(daily, millis("2027-03-28", 0, 0))
        assertEquals(
            java.time.OffsetDateTime.parse("2027-03-28T04:30+03:00").toInstant().toEpochMilli(),
            gapDay
        )
        assertEquals(
            java.time.OffsetDateTime.parse("2027-03-29T03:30+03:00").toInstant().toEpochMilli(),
            MedicationReminderScheduler.nextValidOccurrenceAfterTrigger(daily, gapDay!!, gapDay)
        )
    }

    @Test
    fun `occurrences are planned on the Tallinn date whatever the device zone`() {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            val oneDay = entry(startDate = "2026-07-02", endDate = "2026-07-02")
            val now = java.time.Instant.parse("2026-07-01T22:30:00Z")
            assertEquals(
                java.time.Instant.parse("2026-07-02T05:00:00Z").toEpochMilli(),
                MedicationReminderScheduler.initialValidOccurrence(oneDay, now.toEpochMilli())
            )
            assertEquals("2026-07-02", ee.nano.util.DateUtils.today(object : ee.nano.util.IClock {
                override fun nowInstant() = now
            }))
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun `a reminder recently delivered is not planned again, an older one is`() {
        val daily = entry(startDate = "2026-08-01")
        val fired = millis("2026-08-11", 8, 0)
        val now = millis("2026-08-11", 8, 20)
        assertEquals(
            millis("2026-08-12", 8, 0),
            MedicationReminderScheduler.initialValidOccurrence(daily, now, lastFiredMillis = fired)
        )
        assertEquals(fired, MedicationReminderScheduler.initialValidOccurrence(daily, now))
        assertEquals(
            millis("2026-08-11", 8, 0),
            MedicationReminderScheduler.initialValidOccurrence(
                daily, millis("2026-08-11", 6, 0), lastFiredMillis = fired
            )
        )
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
    fun `a dose is snoozed at most three times and never past the end of its dose day`() {
        val noon = millis("2026-08-11", 12, 0)
        val twenty = TimeUnit.MINUTES.toMillis(20)
        assertEquals(noon + twenty, MedicationReminderScheduler.snoozeTrigger(noon, "2026-08-11", snoozesSoFar = 0))
        assertEquals(noon + twenty, MedicationReminderScheduler.snoozeTrigger(noon, "2026-08-11", snoozesSoFar = 2))
        assertNull(MedicationReminderScheduler.snoozeTrigger(noon, "2026-08-11", snoozesSoFar = 3))
        assertEquals(
            millis("2026-08-11", 23, 59),
            MedicationReminderScheduler.snoozeTrigger(millis("2026-08-11", 23, 39), "2026-08-11", snoozesSoFar = 0)
        )
        assertNull(MedicationReminderScheduler.snoozeTrigger(millis("2026-08-11", 23, 40), "2026-08-11", snoozesSoFar = 0))
        assertNull(MedicationReminderScheduler.snoozeTrigger(millis("2026-08-12", 8, 0), "2026-08-11", snoozesSoFar = 0))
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

    private fun millis(
        date: String,
        hour: Int,
        minute: Int,
        second: Int = 0,
        millisecond: Int = 0
    ): Long {
        val parts = date.split("-").map(String::toInt)
        return Calendar.getInstance(TimeZone.getTimeZone("Europe/Tallinn")).apply {
            clear()
            set(parts[0], parts[1] - 1, parts[2], hour, minute, second)
            set(Calendar.MILLISECOND, millisecond)
        }.timeInMillis
    }
}
