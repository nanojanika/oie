package ee.nano.domain.usecase

import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.util.DateUtils
import ee.nano.util.fallbackOnError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class SyncMedicationStatusesUseCase(
    private val medications: IMedicationRepository,
    private val reminderScheduler: IMedicationReminderScheduler
) {
    suspend operator fun invoke(today: String) {
        fallbackOnError(Unit, "Medication status update") {
            medications.syncMedicationStatuses(today).forEach { id ->
                val stored = fallbackOnError(null, "Stored medication course") { medications.getMedicationEntry(id) }
                if (stored != null) reminderScheduler.cancelReminder(stored) else reminderScheduler.cancelReminder(id, null)
            }
        }
    }

    fun startDaily(
        scope: CoroutineScope,
        today: () -> String = DateUtils::today,
        checkEveryMillis: Long = DAY_CHECK_INTERVAL_MILLIS
    ): Job = scope.launch {
        var synced: String? = null
        while (isActive) {
            val day = today()
            if (day != synced) {
                invoke(day)
                synced = day
            }
            delay(checkEveryMillis)
        }
    }

    companion object {
        const val DAY_CHECK_INTERVAL_MILLIS = 60_000L
    }
}
