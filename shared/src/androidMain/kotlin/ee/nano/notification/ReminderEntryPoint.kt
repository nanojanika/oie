package ee.nano.notification

import ee.nano.domain.repository.MedicationChangeSignal
import ee.nano.di.runningApplicationScope
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.data.local.DiaryDatabase
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineScope
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

internal object ReminderEntryPoint : KoinComponent {
    val database: DiaryDatabase get() = get()
    val scheduler: MedicationReminderScheduler get() = get()

    val medications: IMedicationRepository get() = get()

    val profile: IUserProfileRepository get() = get()

    val clock: IClock get() = get()

    val personCache: IPersonCacheRepository get() = get()

    val medicationChanges: MedicationChangeSignal? get() = getKoin().getOrNull()

    val scope: CoroutineScope get() = runningApplicationScope()
}
