package ee.nano.notification

import kotlin.time.Duration.Companion.hours

enum class OccurrenceVerdict { SHOW, SKIP, STOP }

data class SettledCourse(val next: Long?, val lastFired: Long?, val fireNow: Long?, val stopped: Boolean)

data class WindowCandidate<T>(val triggerMillis: Long, val identifier: String, val value: T)

object ReminderRolling {

    const val WINDOW_LIMIT = 60

    val MISSED_GRACE_MS: Long = 1.hours.inWholeMilliseconds

    private const val MAX_STEPS = 1_000

    const val REQUEST_PREFIX = "ee.nano.reminder."

    fun occurrenceRequestId(alarmIdentity: Int, doseDay: String): String = "$REQUEST_PREFIX$alarmIdentity.$doseDay"

    fun snoozeRequestId(snoozeIdentity: Int): String = "$REQUEST_PREFIX$snoozeIdentity"

    fun isReminderRequest(identifier: String): Boolean = identifier.startsWith(REQUEST_PREFIX)

    fun belongsToCourse(identifier: String, alarmIdentity: Int, snoozeIdentity: Int): Boolean =
        identifier.startsWith("$REQUEST_PREFIX$alarmIdentity.") || identifier == snoozeRequestId(snoozeIdentity)

    fun lastDelivered(handed: Collection<Long>, nowMillis: Long): Long? = handed.filter { it <= nowMillis }.maxOrNull()

    suspend fun settle(
        next: Long?,
        handed: Set<Long>,
        nowMillis: Long,
        advance: (Long) -> Long?,
        verdict: suspend (triggerMillis: Long, firesNow: Boolean) -> OccurrenceVerdict
    ): SettledCourse {
        var current = next
        var lastFired = lastDelivered(handed, nowMillis)
        var fireNow: Long? = null
        var steps = 0
        while (current != null && current <= nowMillis && steps++ < MAX_STEPS) {
            lastFired = maxOf(lastFired ?: current, current)
            if (current !in handed) {
                val firesNow = current >= nowMillis - MISSED_GRACE_MS
                when (verdict(current, firesNow)) {
                    OccurrenceVerdict.STOP -> return SettledCourse(null, lastFired, fireNow, stopped = true)
                    OccurrenceVerdict.SHOW -> if (firesNow) fireNow = current
                    OccurrenceVerdict.SKIP -> Unit
                }
            }
            current = advance(current)
        }
        return SettledCourse(current, lastFired, fireNow, stopped = false)
    }

    suspend fun upcoming(
        next: Long?,
        limit: Int,
        advance: (Long) -> Long?,
        verdict: suspend (triggerMillis: Long) -> OccurrenceVerdict
    ): List<Long> {
        val shown = mutableListOf<Long>()
        var current = next
        var steps = 0
        while (current != null && shown.size < limit && steps++ < MAX_STEPS) {
            when (verdict(current)) {
                OccurrenceVerdict.SHOW -> shown += current
                OccurrenceVerdict.SKIP -> Unit
                OccurrenceVerdict.STOP -> return shown
            }
            val following = advance(current) ?: return shown
            if (following <= current) return shown
            current = following
        }
        return shown
    }

    fun <T> selectWindow(candidates: List<WindowCandidate<T>>, limit: Int = WINDOW_LIMIT): List<WindowCandidate<T>> =
        candidates
            .sortedWith(compareBy<WindowCandidate<T>>({ it.triggerMillis }, { it.identifier }))
            .distinctBy { it.identifier }
            .take(limit.coerceAtLeast(0))
}
