package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.statusOn
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationCourses
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.util.fallbackOnError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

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
        today: () -> String,
        checkEvery: Duration = DAY_CHECK_INTERVAL
    ): Job = scope.launch {
        var synced: String? = null
        while (isActive) {
            val day = today()
            if (day != synced) {
                invoke(day)
                synced = day
            }
            delay(checkEvery)
        }
    }

    companion object {
        val DAY_CHECK_INTERVAL = 1.minutes
    }
}
