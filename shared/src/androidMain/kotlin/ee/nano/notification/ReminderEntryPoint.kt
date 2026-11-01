package ee.nano.notification

import ee.nano.domain.repository.MedicationChangeSignal
import ee.nano.di.runningApplicationScope
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.data.local.DiaryDatabase
import ee.nano.sync.AccountDeletionGuard
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineScope

internal object ReminderEntryPoint {
    val database: DiaryDatabase get() = roles.database
    val scheduler: MedicationReminderScheduler get() = roles.scheduler

    val medications: IMedicationRepository get() = roles.medications

    val profile: IUserProfileRepository get() = roles.profile

    val clock: IClock get() = roles.clock

    val deletionGuard: AccountDeletionGuard get() = roles.deletionGuard

    val personCache: IPersonCacheRepository get() = roles.personCache

    val medicationChanges: MedicationChangeSignal? get() = ReminderRoleBindings.roles?.medicationChanges

    val scope: CoroutineScope get() = runningApplicationScope()

    private val roles: ReminderRoles
        get() = checkNotNull(ReminderRoleBindings.roles) { "the app's graph has not been created" }
}
