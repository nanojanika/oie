package ee.nano.di.metro

import ee.nano.app.BuildFlags
import ee.nano.data.local.iosDiaryDatabaseExists
import ee.nano.notification.IosReminderNotifications
import ee.nano.sync.FirstLaunchSignOut
import ee.nano.sync.IFirebaseProvider
import ee.nano.sync.installFirestoreErrorCodes
import ee.nano.util.AppLog
import ee.nano.util.DateUtils
import ee.nano.util.IosLogSink
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalAtomicApi::class)
fun startIosRuntime(flags: BuildFlags) {
    AppLog.install(debug = flags.debug, sink = IosLogSink)
    installFirestoreErrorCodes()
    val databaseExisted = iosDiaryDatabaseExists()
    val graph = initAppGraph(IosPlatformContext, flags)
    if (runtimeStarted.compareAndSet(false, true)) {
        if (!flags.firebaseConfigured) {
            AppLog.i(TAG) { "Firebase target: none (no default Firebase app: GoogleService-Info.plist missing); the app runs offline" }
        }
        firstLaunchSignOut(graph.firebaseProvider, databaseExisted).run()
        graph.syncService
        graph.outboxFlusher.start()
        graph.pendingRemoteCleanupFlusher.start()
        graph.identitySwitchTidyUp.start(graph.applicationScope)
        val clock = graph.clock
        graph.accountDeletionGuard.flushWhenReleased(graph.applicationScope) {
            graph.syncMedicationStatusesUseCase.startDaily(scope = graph.applicationScope, today = { DateUtils.today(clock) })
        }
        IosReminderNotifications.install(graph.iosReminderScheduler)
        graph.iosBackgroundSync.install()
    }
}

private fun firstLaunchSignOut(firebase: IFirebaseProvider, databaseExisted: Boolean): FirstLaunchSignOut =
    FirstLaunchSignOut(
        databaseExisted = databaseExisted,
        hasSession = { firebase.isAvailable && firebase.auth.currentUser != null },
        signOut = { runBlocking { firebase.auth.signOut() } },
    )

@OptIn(ExperimentalAtomicApi::class)
private val runtimeStarted = AtomicBoolean(false)

private const val TAG = "IosRuntime"
