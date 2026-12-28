package ee.nano.notification

import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.domain.model.dayKeyedBounds
import ee.nano.testsupport.TestClock
import ee.nano.util.DateUtils
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

class ReminderPlanningJvmCrossCheckTest {

    private val zone: ZoneId = ZoneId.of("Europe/Tallinn")

    private fun pollenInitialValidOccurrence(entry: MedicationEntry, nowMillis: Long, lastFiredMillis: Long? = null): Long? {
        if (nowMillis == Long.MAX_VALUE) return null
        val graceStart = nowMillis - MISSED_REMINDER_GRACE_MS
        val recentlyFired = lastFiredMillis
            ?.takeIf { it in graceStart..(nowMillis + MISSED_REMINDER_GRACE_MS) }
        return pollenNextValidOccurrence(entry, maxOf(graceStart, recentlyFired?.plus(1) ?: graceStart))
    }

    private fun pollenNextValidOccurrenceAfterTrigger(entry: MedicationEntry, prevTriggerMillis: Long, nowMillis: Long): Long? =
        pollenNextValidOccurrence(entry, maxOf(prevTriggerMillis + SCHEDULE_BUFFER_MS, nowMillis + SCHEDULE_BUFFER_MS))

    private fun pollenNextValidOccurrence(entry: MedicationEntry, notBeforeMillis: Long): Long? {
        val (_, end) = entry.dayKeyedBounds() ?: return null
        val stored = MedicationReminderTime.parseOrNull(MedicationReminderTime.normalize(entry.reminderTime))
        val reminderTime = (stored?.let { LocalTime.of(it.hour, it.minute) } ?: LocalTime.of(8, 0)).withSecond(0).withNano(0)

        var date = Instant.ofEpochMilli(notBeforeMillis).atZone(zone).toLocalDate()
        while (true) {
            val iso = date.toString()
            if (end != null && iso > end) return null
            val at = date.atTime(reminderTime).atZone(zone).toInstant().toEpochMilli()
            if (at >= notBeforeMillis && entry.isActiveOnDate(iso)) return at
            date = date.plusDays(1)
        }
    }

    private fun pollenIsPastCourseEnd(entry: MedicationEntry, triggerAtMillis: Long): Boolean {
        val endDate = entry.endDate ?: return false
        return try {
            val endOfLastDay = LocalDate.parse(endDate)
                .atTime(LocalTime.MAX)
                .atZone(zone)
            triggerAtMillis > endOfLastDay.toInstant().toEpochMilli()
        } catch (_: DateTimeException) {
            false
        }
    }

    private fun pollenSnoozeTrigger(nowMillis: Long, doseDay: String, snoozesSoFar: Int): Long? {
        if (snoozesSoFar >= ReminderPlanning.MAX_SNOOZES) return null
        val trigger = nowMillis + TimeUnit.MINUTES.toMillis(ReminderPlanning.SNOOZE_MINUTES)
        return trigger.takeIf { pollenTallinnDate(it) == doseDay }
    }

    private fun pollenTallinnDate(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toString()

    private val times = listOf("00:00", "00:30", "02:00", "02:30", "02:59", "03:00", "03:30", "03:59", "04:00", "04:30", "08:00", "12:00", "23:59")

    private fun courses(time: String): List<MedicationEntry> = listOf(
        entry(startDate = "2026-01-01", reminderTime = time),
        entry(startDate = "2026-01-01", interval = 2, reminderTime = time),
        entry(startDate = "2026-01-04", type = ReminderType.WEEKLY, weekdays = "7", reminderTime = time),
        entry(startDate = "2026-01-04", type = ReminderType.WEEKLY, reminderTime = time),
        entry(startDate = "2026-01-01", type = ReminderType.WEEKDAYS, weekdays = "1,3,5", reminderTime = time),
        entry(startDate = "2026-01-29", type = ReminderType.MONTHLY, interval = 29, reminderTime = time),
        entry(startDate = "2026-01-25", type = ReminderType.MONTHLY, interval = 25, reminderTime = time),
        entry(startDate = "2026-01-01", endDate = "2026-03-29", reminderTime = time),
        entry(startDate = "2026-01-01", endDate = "2026-10-25", reminderTime = time),
    )

    private fun describe(course: MedicationEntry, time: String, millis: Long): String =
        "${course.reminderType} every ${course.reminderIntervalDays} [${course.reminderWeekdays}] until ${course.endDate} at $time, from ${Instant.ofEpochMilli(
            millis
        )}"

    @Test
    fun `nextValidOccurrence is pollen's for every hour of both switch windows at thirteen times of day`() {
        inEachDeviceZone {
            for (notBefore in instants("2026-03-20", "2026-04-07", HOUR) + instants("2026-10-16", "2026-11-03", HOUR)) {
                for (time in times) for (course in courses(time)) {
                    assertEquals(
                        pollenNextValidOccurrence(course, notBefore),
                        ReminderPlanning.nextValidOccurrence(course, notBefore),
                        describe(course, time, notBefore)
                    )
                }
            }
        }
    }

    @Test
    fun `nextValidOccurrenceAfterTrigger chains are pollen's for forty steps through both switches`() {
        inEachDeviceZone {
            for (start in listOf("2026-03-01", "2026-10-01")) for (time in times) for (course in courses(time)) {
                val from = LocalDate.parse(start).atStartOfDay(zone).toInstant().toEpochMilli()
                var expected = pollenNextValidOccurrence(course, from)
                var actual = ReminderPlanning.nextValidOccurrence(course, from)
                for (step in 0 until 40) {
                    assertEquals(expected, actual, "step $step of ${describe(course, time, from)}")
                    val prev = expected ?: break
                    expected = pollenNextValidOccurrenceAfterTrigger(course, prev, prev)
                    actual = ReminderPlanning.nextValidOccurrenceAfterTrigger(course, prev, prev)
                }
            }
        }
    }

    @Test
    fun `initialValidOccurrence is pollen's every ten minutes of the switch days with and without a recent delivery`() {
        inEachDeviceZone {
            for (now in switchDays(10 * MINUTE)) for (time in listOf("02:30", "03:30", "04:00", "08:00")) for (course in courses(time)) {
                for (lastFired in listOf(null, now - 30 * MINUTE, pollenNextValidOccurrence(course, now - 2 * HOUR))) {
                    assertEquals(
                        pollenInitialValidOccurrence(course, now, lastFired),
                        ReminderPlanning.initialValidOccurrence(course, now, lastFired),
                        "last fired $lastFired, ${describe(course, time, now)}"
                    )
                }
            }
        }
    }

    @Test
    fun `tallinnDate is pollen's for every minute of the switch days and at every midnight's millisecond`() {
        inEachDeviceZone {
            for (millis in switchDays(MINUTE) + midnights().flatMap { listOf(it - 1, it, it + 1) }) {
                assertEquals(pollenTallinnDate(millis), ReminderPlanning.tallinnDate(millis), Instant.ofEpochMilli(millis).toString())
            }
        }
    }

    @Test
    fun `snoozeTrigger is pollen's for every minute of the switch days at every count on the dose day and the day before`() {
        inEachDeviceZone {
            for (now in switchDays(MINUTE)) {
                val today = pollenTallinnDate(now)
                val yesterday = LocalDate.parse(today).minusDays(1).toString()
                for (doseDay in listOf(today, yesterday)) for (snoozes in 0..ReminderPlanning.MAX_SNOOZES) {
                    assertEquals(
                        pollenSnoozeTrigger(now, doseDay, snoozes),
                        ReminderPlanning.snoozeTrigger(now, doseDay, snoozes),
                        "dismissed ${Instant.ofEpochMilli(now)} on $doseDay after $snoozes"
                    )
                }
            }
        }
    }

    @Test
    fun `isPastCourseEnd is pollen's for every millisecond around every midnight of the switch windows`() {
        inEachDeviceZone {
            val ends = (27..31).map { "2026-03-$it" } + (23..27).map { "2026-10-$it" } + listOf(null, "bad", "2026-02-30")
            for (end in ends) {
                val course = entry(startDate = "2026-01-01", endDate = end)
                for (midnight in midnights()) for (trigger in (midnight - 1_000)..(midnight + 1_000)) {
                    assertEquals(
                        pollenIsPastCourseEnd(course, trigger),
                        ReminderPlanning.isPastCourseEnd(course, trigger),
                        "until $end at ${Instant.ofEpochMilli(trigger)}"
                    )
                }
            }
        }
    }

    @Test
    fun `occurrences are planned on the Tallinn date whatever the device zone`() {
        inDeviceZone("America/New_York") {
            val oneDay = entry(startDate = "2026-07-02", endDate = "2026-07-02")
            val now = Instant.parse("2026-07-01T22:30:00Z")
            assertEquals(
                Instant.parse("2026-07-02T05:00:00Z").toEpochMilli(),
                ReminderPlanning.initialValidOccurrence(oneDay, now.toEpochMilli())
            )
            assertEquals("2026-07-02", DateUtils.today(TestClock(kotlin.time.Instant.fromEpochMilliseconds(now.toEpochMilli()))))
        }
    }

    private fun instants(from: String, toExclusive: String, stepMillis: Long): List<Long> {
        val start = LocalDate.parse(from).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.parse(toExclusive).atStartOfDay(zone).toInstant().toEpochMilli()
        return generateSequence(start) { it + stepMillis }.takeWhile { it < end }.toList()
    }

    private fun switchDays(stepMillis: Long): List<Long> =
        instants("2026-03-28", "2026-03-31", stepMillis) + instants("2026-10-24", "2026-10-27", stepMillis)

    private fun midnights(): List<Long> =
        instants("2026-03-27", "2026-04-02", DAY) + instants("2026-10-23", "2026-10-29", DAY)

    private fun inDeviceZone(id: String, block: () -> Unit) {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(id))
            block()
        } finally {
            TimeZone.setDefault(original)
        }
    }

    private fun inEachDeviceZone(block: () -> Unit) {
        block()
        inDeviceZone("America/New_York", block)
    }

    private fun entry(
        startDate: String,
        endDate: String? = null,
        type: ReminderType = ReminderType.DAYS,
        interval: Int = 1,
        weekdays: String = "",
        reminderTime: String = "08:00"
    ) = MedicationEntry(
        id = 42L,
        medicationId = 7L,
        startDate = startDate,
        endDate = endDate,
        reminderEnabled = true,
        reminderType = type,
        reminderIntervalDays = interval,
        reminderWeekdays = weekdays,
        reminderTime = reminderTime
    )

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
        const val SCHEDULE_BUFFER_MS = 60_000L
        val MISSED_REMINDER_GRACE_MS = TimeUnit.HOURS.toMillis(1)
    }
}
