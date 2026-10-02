package ee.nano.notification

import ee.nano.domain.repository.IMedicationRepository
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

internal object ReminderMedications : KoinComponent {
    val repository: IMedicationRepository get() = get()
}
