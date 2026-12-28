package ee.nano.notification

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.testsupport.TestClock
import ee.nano.util.DateUtils
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.TransitionHandler.Companion.USE_OFFSET_BEFORE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class ReminderPlanningRegressionTest {

    @Test
    fun `initial scheduling has 1-hour grace period for missed reminders`() {
        val daily = entry(startDate = "2026-08-01", reminderTime = "09:30")

        assertEquals(
            millis("2026-08-12", 9, 30),
            ReminderPlanning.initialValidOccurrence(
                daily,
                millis("2026-08-12", 10, 0)
            )
        )

        assertEquals(
            millis("2026-08-12", 9, 30),
            ReminderPlanning.initialValidOccurrence(
                daily,
                millis("2026-08-12", 10, 29)
            )
        )

        assertEquals(
            millis("2026-08-13", 9, 30),
            ReminderPlanning.initialValidOccurrence(
                daily,
                millis("2026-08-12", 10, 31)
            )
        )
    }

    @Test
    fun `initial scheduling waits for future start and DAYS cadence`() {
        val future = entry(startDate = "2026-08-15", reminderTime = "09:30")
        assertEquals(
            millis("2026-08-15", 9, 30),
            ReminderPlanning.nextValidOccurrence(future, millis("2026-08-11", 12, 0))
        )

        val alternateDays = entry(startDate = "2026-08-10", interval = 2, reminderTime = "08:00")
        assertEquals(
            millis("2026-08-12", 8, 0),
            ReminderPlanning.nextValidOccurrence(alternateDays, millis("2026-08-11", 9, 0))
        )
    }

    @Test
    fun `a timestamped start schedules from its Tallinn day and an unreadable course gets no alarm`() {
        val timestamped = entry(startDate = "2026-08-09T22:30:00Z", interval = 2, reminderTime = "08:00")
        assertEquals(millis("2026-08-12", 8, 0), ReminderPlanning.nextValidOccurrence(timestamped, millis("2026-08-11", 9, 0)))
        assertEquals(millis("2026-08-10", 8, 0), ReminderPlanning.nextValidOccurrence(timestamped, millis("2026-08-09", 9, 0)))

        for (unreadable in listOf(entry(startDate = ""), entry(startDate = "8.6.2026"), entry(startDate = "2026-08-01", endDate = "bad"))) {
            assertNull(ReminderPlanning.nextValidOccurrence(unreadable, millis("2026-08-11", 9, 0)))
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
            ReminderPlanning.initialValidOccurrence(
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
            ReminderPlanning.initialValidOccurrence(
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
            ReminderPlanning.initialValidOccurrence(
                endingToday,
                millis("2026-08-12", 9, 30)
            )
        )
        assertNull(
            ReminderPlanning.initialValidOccurrence(
                endingToday,
                millis("2026-08-12", 10, 31)
            )
        )
    }

    @Test
    fun `initial scheduling has no future instant after maximum timestamp`() {
        assertNull(
            ReminderPlanning.initialValidOccurrence(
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
            ReminderPlanning.nextValidOccurrenceAfterTrigger(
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
            ReminderPlanning.nextValidOccurrence(weekly, millis("2026-08-06", 8, 0))
        )

        val weekdays = entry(
            startDate = "2026-08-01",
            type = ReminderType.WEEKDAYS,
            weekdays = "1,3,5"
        )
        assertEquals(
            millis("2026-08-12", 8, 0),
            ReminderPlanning.nextValidOccurrence(weekdays, millis("2026-08-11", 9, 0))
        )
    }

    @Test
    fun `empty weekday fallback advances safely and monthly clamps a missing day to the month's end`() {
        val emptyWeekdays = entry(startDate = "2026-08-01", type = ReminderType.WEEKDAYS, weekdays = "bad")
        assertEquals(
            millis("2026-08-12", 8, 0),
            ReminderPlanning.nextValidOccurrence(emptyWeekdays, millis("2026-08-11", 9, 0))
        )

        val monthly = entry(
            startDate = "2026-01-31",
            type = ReminderType.MONTHLY,
            interval = 31
        )
        assertEquals(
            millis("2026-04-30", 8, 0),
            ReminderPlanning.nextValidOccurrence(monthly, millis("2026-04-01", 0, 0))
        )
        assertEquals(
            millis("2026-05-31", 8, 0),
            ReminderPlanning.nextValidOccurrence(monthly, millis("2026-05-01", 0, 0))
        )
        assertEquals(
            millis("2026-02-28", 8, 0),
            ReminderPlanning.nextValidOccurrence(monthly, millis("2026-02-01", 0, 0))
        )
    }

    @Test
    fun `ended course has no next occurrence`() {
        val ended = entry(startDate = "2026-08-01", endDate = "2026-08-10")
        assertNull(ReminderPlanning.nextValidOccurrence(ended, millis("2026-08-11", 0, 0)))
    }

    @Test
    fun `DAYS cadence stays anchored across Tallinn daylight saving change`() {
        val alternateDays = entry(startDate = "2026-03-28", interval = 2)
        assertEquals(
            millis("2026-03-30", 8, 0),
            ReminderPlanning.nextValidOccurrence(
                alternateDays,
                millis("2026-03-29", 9, 0)
            )
        )
    }

    @Test
    fun `a reminder time in the daylight saving gap keeps its time on the following days`() {
        val daily = entry(startDate = "2027-03-28", reminderTime = "03:30")
        val gapDay = ReminderPlanning.nextValidOccurrence(daily, millis("2027-03-28", 0, 0))
        assertEquals(
            offsetMillis("2027-03-28T04:30+03:00"),
            gapDay
        )
        assertEquals(
            offsetMillis("2027-03-29T03:30+03:00"),
            ReminderPlanning.nextValidOccurrenceAfterTrigger(daily, gapDay!!, gapDay)
        )
    }

    @Test
    fun `occurrences are planned on the Tallinn date whatever the device zone`() {
        val oneDay = entry(startDate = "2026-07-02", endDate = "2026-07-02")
        val now = Instant.parse("2026-07-01T22:30:00Z")
        assertEquals(
            Instant.parse("2026-07-02T05:00:00Z").toEpochMilliseconds(),
            ReminderPlanning.initialValidOccurrence(oneDay, now.toEpochMilliseconds())
        )
        assertEquals("2026-07-02", DateUtils.today(TestClock(now)))
    }

    @Test
    fun `a reminder recently delivered is not planned again - an older one is`() {
        val daily = entry(startDate = "2026-08-01")
        val fired = millis("2026-08-11", 8, 0)
        val now = millis("2026-08-11", 8, 20)
        assertEquals(
            millis("2026-08-12", 8, 0),
            ReminderPlanning.initialValidOccurrence(daily, now, lastFiredMillis = fired)
        )
        assertEquals(fired, ReminderPlanning.initialValidOccurrence(daily, now))
        assertEquals(
            millis("2026-08-11", 8, 0),
            ReminderPlanning.initialValidOccurrence(
                daily,
                millis("2026-08-11", 6, 0),
                lastFiredMillis = fired
            )
        )
    }

    @Test
    fun `a dose is snoozed at most three times and never past the end of its dose day`() {
        val noon = millis("2026-08-11", 12, 0)
        val twenty = 20.minutes.inWholeMilliseconds
        assertEquals(noon + twenty, ReminderPlanning.snoozeTrigger(noon, "2026-08-11", snoozesSoFar = 0))
        assertEquals(noon + twenty, ReminderPlanning.snoozeTrigger(noon, "2026-08-11", snoozesSoFar = 2))
        assertNull(ReminderPlanning.snoozeTrigger(noon, "2026-08-11", snoozesSoFar = 3))
        assertEquals(
            millis("2026-08-11", 23, 59),
            ReminderPlanning.snoozeTrigger(millis("2026-08-11", 23, 39), "2026-08-11", snoozesSoFar = 0)
        )
        assertNull(ReminderPlanning.snoozeTrigger(millis("2026-08-11", 23, 40), "2026-08-11", snoozesSoFar = 0))
        assertNull(ReminderPlanning.snoozeTrigger(millis("2026-08-12", 8, 0), "2026-08-11", snoozesSoFar = 0))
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
        return LocalDateTime(parts[0], parts[1], parts[2], hour, minute, second, millisecond * 1_000_000)
            .toInstant(DateUtils.APP_ZONE, USE_OFFSET_BEFORE)
            .toEpochMilliseconds()
    }

    private fun offsetMillis(text: String): Long =
        DateUtils.ISO_OFFSET_DATE_TIME_LENIENT.parse(text).toInstantUsingOffset().toEpochMilliseconds()
}
