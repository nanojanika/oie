package ee.nano.notification

import ee.nano.domain.repository.MedicationChangeSignal
import ee.nano.data.local.DiaryDatabase
import ee.nano.di.metro.AppGraph
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.SyncAuthState
import ee.nano.sync.AccountDeletionGuard
import ee.nano.util.IClock
import kotlin.concurrent.Volatile

internal interface ReminderRoles {
    val database: DiaryDatabase
    val scheduler: MedicationReminderScheduler
    val medications: IMedicationRepository
    val profile: IUserProfileRepository
    val clock: IClock
    val personCache: IPersonCacheRepository
    val medicationChanges: MedicationChangeSignal?
    val deletionGuard: AccountDeletionGuard
}

internal interface ReminderSyncRoleSource {
    val auth: SyncAuthState?
    val linkedChildren: LinkedChildrenData?
    val medicationWrites: MedicationRemoteWrites?
    val remoteDeletes: RemoteDeleteQueue?
    val account: AccountCommands?
}

internal open class GraphReminderRoles(private val graph: AppGraph) : ReminderRoles {
    override val database: DiaryDatabase get() = graph.diaryDatabase
    override val scheduler: MedicationReminderScheduler get() = graph.androidReminderScheduler
    override val medications: IMedicationRepository get() = graph.medicationRepository
    override val profile: IUserProfileRepository get() = graph.userProfileRepository
    override val clock: IClock get() = graph.clock
    override val personCache: IPersonCacheRepository get() = graph.personCacheRepository
    override val medicationChanges: MedicationChangeSignal? get() = graph.medicationChangeSignal
    override val deletionGuard: AccountDeletionGuard get() = graph.accountDeletionGuard
}

internal class GraphReminderSyncRoles(private val graph: AppGraph) : ReminderSyncRoleSource {
    override val auth: SyncAuthState get() = graph.syncAuthState
    override val linkedChildren: LinkedChildrenData get() = graph.linkedChildrenData
    override val medicationWrites: MedicationRemoteWrites get() = graph.medicationRemoteWrites
    override val remoteDeletes: RemoteDeleteQueue get() = graph.remoteDeleteQueue
    override val account: AccountCommands get() = graph.accountCommands
}

internal object ReminderRoleBindings {
    @Volatile
    var roles: ReminderRoles? = null

    @Volatile
    var syncRoles: ReminderSyncRoleSource? = null

    fun bind(graph: AppGraph?, withSync: Boolean) {
        roles = graph?.let(::GraphReminderRoles)
        syncRoles = graph?.takeIf { withSync }?.let(::GraphReminderSyncRoles)
    }
}
