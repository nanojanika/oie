package ee.nano.notification

import ee.nano.domain.repository.IMedicationRepository
import ee.nano.di.runningApplicationScope
import kotlinx.coroutines.CoroutineScope
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

internal object ReminderMedications : KoinComponent {
    val repository: IMedicationRepository get() = get()
}

internal object ReminderCoroutines {
    val scope: CoroutineScope get() = runningApplicationScope()
}
