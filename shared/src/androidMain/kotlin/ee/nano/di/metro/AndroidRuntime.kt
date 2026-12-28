package ee.nano.di.metro

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.ViewModelProvider
import androidx.work.Configuration
import ee.nano.app.BuildFlags
import ee.nano.data.local.UserProfileStore
import ee.nano.notification.NotificationChannels
import ee.nano.notification.ReminderRoleBindings
import ee.nano.sync.installFirestoreErrorCodes
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds

fun startAndroidRuntime(context: Context, flags: BuildFlags) {
    val appContext = context.applicationContext
    installFirestoreErrorCodes()
    val graph = initAppGraph(appContext, flags)
    ReminderRoleBindings.bind(graph, withSync = true)
    graph.syncService
    graph.outboxFlusher.start()
    graph.pendingRemoteCleanupFlusher.start()
    graph.identitySwitchTidyUp.start(graph.applicationScope)
    graph.syncBacklogScheduler.start()
    val clock = graph.clock
    graph.accountDeletionGuard.flushWhenReleased(graph.applicationScope) {
        graph.syncMedicationStatusesUseCase.startDaily(scope = graph.applicationScope, today = { DateUtils.today(clock) })
    }
    NotificationChannels.refresh(appContext, graph.userProfileRepository.getLanguage())
}

fun androidWorkManagerConfiguration(): Configuration =
    Configuration.Builder().apply {
        appGraphOrNull?.syncWorkerFactory?.let(::setWorkerFactory)
    }.build()

fun appViewModelFactory(): ViewModelProvider.Factory = appGraph.metroViewModelFactory

@VisibleForTesting
fun installTestAppGraph(context: Context, clock: IClock? = null) {
    uninstallTestAppGraph()
    val appContext = context.applicationContext
    val graph = if (clock == null) createAppGraph(appContext, TEST_GRAPH_FLAGS) else createAppGraph(appContext, TEST_GRAPH_FLAGS, clock)
    replaceAppGraphForTests(graph)
    ReminderRoleBindings.bind(graph, withSync = false)
}

@VisibleForTesting
fun testAppGraphProfileStore(): UserProfileStore = appGraph.userProfileStore

@VisibleForTesting
fun uninstallTestAppGraph() {
    val graph = appGraphOrNull ?: return
    runBlocking { withTimeout(TEST_GRAPH_STOP_TIMEOUT) { graph.applicationScope.coroutineContext[Job]?.cancelAndJoin() } }
    val _ = runCatching { graph.diaryDatabase.close() }
    replaceAppGraphForTests(null)
    ReminderRoleBindings.bind(null, withSync = false)
}

private val TEST_GRAPH_STOP_TIMEOUT = 10.seconds

private val TEST_GRAPH_FLAGS = BuildFlags(debug = true, useFirebaseEmulators = false, firebaseEmulatorHost = "", firebaseDebugProduction = false)
