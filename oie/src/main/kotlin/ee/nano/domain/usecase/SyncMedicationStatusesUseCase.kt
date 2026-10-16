package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.statusOn
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationCourses
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.util.DateUtils
import ee.nano.util.fallbackOnError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class SyncMedicationStatusesUseCase(
    private val medications: IMedicationCourses,
    private val reminderScheduler: IMedicationReminderScheduler,
    private val remoteWrites: RemoteWriteRouter
) {
    suspend operator fun invoke(today: String) {
        fallbackOnError(Unit, "Medication status update") {
            medications.getUncompletedMedicationEntries().forEach { course ->
                val status = course.statusOn(today)
                if (status == course.status) return@forEach
                remoteWrites.queueMedicationStatus(course, status)
                medications.updateMedicationStatus(course.id, status)
                if (status == MedicationStatus.COMPLETED) reminderScheduler.cancelReminder(course.copy(status = status))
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
