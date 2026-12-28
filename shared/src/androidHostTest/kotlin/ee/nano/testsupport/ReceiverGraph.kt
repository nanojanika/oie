package ee.nano.testsupport

import android.app.Application
import ee.nano.app.BuildFlags
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.UserProfileStore
import ee.nano.di.metro.AppGraph
import ee.nano.di.metro.appGraphOrNull
import ee.nano.di.metro.createAppGraph
import ee.nano.di.metro.replaceAppGraphForTests
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.SyncAuthState
import ee.nano.notification.GraphReminderRoles
import ee.nano.notification.MedicationReminderScheduler
import ee.nano.notification.ReminderRoleBindings
import ee.nano.notification.ReminderRoles
import ee.nano.notification.ReminderSyncRoleSource
import ee.nano.sync.AccountDeletionGuard
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds

private val RECEIVER_TEST_FLAGS = BuildFlags(debug = true, useFirebaseEmulators = false, firebaseEmulatorHost = "", firebaseDebugProduction = false)

internal fun startReceiverGraph(app: Application, clock: IClock = DefaultClock()) {
    stopReceiverGraph()
    val graph = createAppGraph(app, RECEIVER_TEST_FLAGS, clock)
    replaceAppGraphForTests(graph)
    ReminderRoleBindings.bind(graph, withSync = false)
}

internal fun bindReceiverSyncRoles(roles: FakeSyncRoles) {
    ReminderRoleBindings.syncRoles = object : ReminderSyncRoleSource {
        override val auth: SyncAuthState = roles
        override val linkedChildren: LinkedChildrenData = roles
        override val medicationWrites: MedicationRemoteWrites = roles
        override val remoteDeletes: RemoteDeleteQueue? = null
        override val account: AccountCommands = roles
    }
}

internal fun bindReceiverMedications(app: Application, medications: IMedicationRepository) {
    val graph = receiverGraph
    val scheduler = MedicationReminderScheduler(app, medications, graph.personCacheRepository, graph.clock, graph.applicationScope, graph.accountDeletionGuard)
    ReminderRoleBindings.roles = object : GraphReminderRoles(graph) {
        override val medications: IMedicationRepository = medications
        override val scheduler: MedicationReminderScheduler = scheduler
    }
}

private val receiverGraph: AppGraph get() = checkNotNull(appGraphOrNull) { "startReceiverGraph() has not run" }

private val receiverRoles: ReminderRoles get() = checkNotNull(ReminderRoleBindings.roles) { "startReceiverGraph() has not run" }

internal fun receiverScheduler(): MedicationReminderScheduler = receiverRoles.scheduler

internal fun receiverDeletionGuard(): AccountDeletionGuard = receiverRoles.deletionGuard

internal fun receiverDatabase(): DiaryDatabase = receiverRoles.database

internal fun receiverProfileStore(): UserProfileStore = receiverGraph.userProfileStore

internal fun closeReceiverDatabase() {
    val _ = appGraphOrNull?.let { graph -> runCatching { graph.diaryDatabase.close() } }
}

internal fun stopReceiverGraph() {
    val graph = appGraphOrNull ?: return
    runBlocking { withTimeout(10.seconds) { graph.applicationScope.coroutineContext[Job]?.cancelAndJoin() } }
    closeReceiverDatabase()
    replaceAppGraphForTests(null)
    ReminderRoleBindings.bind(null, withSync = false)
}
