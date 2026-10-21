package ee.nano.notification

import ee.nano.di.runningApplicationScope
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.sync.AccountDeletionGuard
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineScope
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

internal object ReminderEntryPoint : KoinComponent {
    val scheduler: MedicationReminderScheduler get() = get()

    val medications: IMedicationRepository get() = get()

    val profile: IUserProfileRepository get() = get()

    val clock: IClock get() = get()

    val deletionGuard: AccountDeletionGuard get() = get()

    val personCache: IPersonCacheRepository get() = get()

    val scope: CoroutineScope get() = runningApplicationScope()
}
