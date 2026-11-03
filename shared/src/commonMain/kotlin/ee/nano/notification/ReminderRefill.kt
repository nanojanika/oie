package ee.nano.notification

data class PendingReminder(val identifier: String, val immediate: Boolean)

data class DeliveredShowing(val identifier: String, val courseKey: String, val deliveredAtSeconds: Double)

object ReminderRefill {

    fun withdrawnRequests(pending: List<PendingReminder>, keep: Set<String>): List<String> =
        pending.filter { ReminderRolling.isReminderRequest(it.identifier) && it.identifier !in keep && !it.immediate }
            .map { it.identifier }

    fun supersededShowings(shown: List<DeliveredShowing>): List<String> =
        shown.groupBy { it.courseKey }.values
            .flatMap { course -> course.sortedByDescending { it.deliveredAtSeconds }.drop(1) }
            .map { it.identifier }
}

suspend fun <T> SettledCourse.windowShowings(
    nowMillis: Long,
    alarmIdentity: Int,
    advance: (Long) -> Long?,
    verdict: suspend (triggerMillis: Long, day: String) -> OccurrenceVerdict,
    showing: (triggerMillis: Long, day: String) -> T
): List<WindowCandidate<T>> {
    val candidates = mutableListOf<WindowCandidate<T>>()
    fireNow?.let { missed ->
        val today = ReminderPlanning.tallinnDate(nowMillis)
        candidates += WindowCandidate(nowMillis, ReminderRolling.occurrenceRequestId(alarmIdentity, today), showing(missed, today))
    }
    if (!stopped) {
        val coming = ReminderRolling.upcoming(next, ReminderRolling.WINDOW_LIMIT, advance) { trigger ->
            verdict(trigger, ReminderPlanning.tallinnDate(trigger))
        }
        coming.forEach { trigger ->
            val day = ReminderPlanning.tallinnDate(trigger)
            candidates += WindowCandidate(trigger, ReminderRolling.occurrenceRequestId(alarmIdentity, day), showing(trigger, day))
        }
    }
    return candidates
}
