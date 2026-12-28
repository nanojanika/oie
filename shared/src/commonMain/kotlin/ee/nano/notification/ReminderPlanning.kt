package ee.nano.notification

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.dayKeyedBounds
import ee.nano.domain.model.MedicationReminderTime

import ee.nano.util.DateUtils
import kotlinx.datetime.DateTimeArithmeticException
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.TransitionHandler.Companion.USE_OFFSET_BEFORE
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

object ReminderPlanning {

    internal val DEFAULT_REMINDER_TIME: LocalTime = LocalTime(8, 0)

    fun alarmEntryId(entry: MedicationEntry): Long = entry.remoteId ?: entry.id

    internal fun initialValidOccurrence(
        entry: MedicationEntry,
        nowMillis: Long,
        lastFiredMillis: Long? = null
    ): Long? {
        if (nowMillis == Long.MAX_VALUE) return null
        val graceStart = nowMillis - MISSED_REMINDER_GRACE_MS
        val recentlyFired = lastFiredMillis
            ?.takeIf { it in graceStart..(nowMillis + MISSED_REMINDER_GRACE_MS) }
        return nextValidOccurrence(entry, maxOf(graceStart, recentlyFired?.plus(1) ?: graceStart))
    }

    internal fun nextValidOccurrenceAfterTrigger(
        entry: MedicationEntry,
        prevTriggerMillis: Long,
        nowMillis: Long
    ): Long? = nextValidOccurrence(
        entry,
        maxOf(prevTriggerMillis + SCHEDULE_BUFFER_MS, nowMillis + SCHEDULE_BUFFER_MS)
    )

    internal fun nextValidOccurrence(entry: MedicationEntry, notBeforeMillis: Long): Long? =
        entry.dayKeyedBounds()?.let { (_, end) -> nextOccurrenceUntil(entry, end, notBeforeMillis) }

    private fun nextOccurrenceUntil(entry: MedicationEntry, end: String?, notBeforeMillis: Long): Long? {
        val reminderTime = (
            MedicationReminderTime.parseOrNull(
                MedicationReminderTime.normalize(entry.reminderTime)
            ) ?: DEFAULT_REMINDER_TIME
            ).let { LocalTime(it.hour, it.minute) }

        var date = Instant.fromEpochMilliseconds(notBeforeMillis).toLocalDateTime(DateUtils.APP_ZONE).date
        while (true) {
            val iso = date.toString()
            if (end != null && iso > end) return null
            val at = date.atTime(reminderTime).toInstant(DateUtils.APP_ZONE, USE_OFFSET_BEFORE).toEpochMilliseconds()
            if (at >= notBeforeMillis && isValidOccurrenceDate(entry, iso)) return at
            date = date.plus(1, DateTimeUnit.DAY)
        }
    }

    internal fun isValidOccurrenceDate(entry: MedicationEntry, dateIso: String): Boolean =
        entry.isActiveOnDate(dateIso)

    internal fun isPastCourseEnd(entry: MedicationEntry, triggerAtMillis: Long): Boolean {
        val endDate = entry.endDate ?: return false
        return try {
            val endOfLastDay = LocalDate.parse(endDate)
                .atTime(LAST_NANOSECOND_OF_DAY)
                .toInstant(DateUtils.APP_ZONE, USE_OFFSET_BEFORE)
            triggerAtMillis > endOfLastDay.toEpochMilliseconds()
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: DateTimeArithmeticException) {
            false
        }
    }

    const val MAX_SNOOZES = 3
    const val SNOOZE_MINUTES = 20L

    internal fun snoozeTrigger(nowMillis: Long, doseDay: String, snoozesSoFar: Int): Long? {
        if (snoozesSoFar >= MAX_SNOOZES) return null
        val trigger = nowMillis + SNOOZE_MINUTES.minutes.inWholeMilliseconds
        return trigger.takeIf { tallinnDate(it) == doseDay }
    }

    internal fun tallinnDate(millis: Long): String =
        Instant.fromEpochMilliseconds(millis).toLocalDateTime(DateUtils.APP_ZONE).date.toString()

    private const val SCHEDULE_BUFFER_MS = 60_000L
    private val LAST_NANOSECOND_OF_DAY = LocalTime(23, 59, 59, 999_999_999)
    private val MISSED_REMINDER_GRACE_MS = 1.hours.inWholeMilliseconds
}
