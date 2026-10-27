package ee.nano.di

import ee.nano.app.BuildFlags
import ee.nano.data.local.UserDefaultsStore
import ee.nano.data.local.iosDiaryDatabaseExists
import ee.nano.domain.repository.IDiaryDatabaseOpener
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.usecase.SyncMedicationStatusesUseCase
import ee.nano.notification.IOS_REMINDER_PLAN_PREFS
import ee.nano.notification.IosDiaryDatabaseOpener
import ee.nano.notification.IosMedicationReminderScheduler
import ee.nano.notification.IosReminderNotifications
import ee.nano.notification.IosReminderSources
import ee.nano.notification.IosReminderStores
import ee.nano.notification.IosReminderSyncInstallState
import ee.nano.notification.REMINDER_FIRE_LOG_PREFS
import ee.nano.notification.ReminderSyncInstallState
import ee.nano.notification.rescheduleAfterBoot
import ee.nano.sync.FirstLaunchSignOut
import ee.nano.sync.IFirebaseProvider
import ee.nano.sync.IdentitySwitchTidyUp
import ee.nano.sync.InstallRecord
import ee.nano.sync.IosBackgroundSync
import ee.nano.sync.IosInstallRecord
import ee.nano.sync.IosSystemNotificationPlatform
import ee.nano.sync.OutboxFlusher
import ee.nano.sync.PendingRemoteCleanupFlusher
import ee.nano.sync.SyncService
import ee.nano.sync.SystemNotificationPlatform
import ee.nano.sync.awaitBackgroundSyncReady
import ee.nano.sync.installFirestoreErrorCodes
import ee.nano.sync.iosRestoredQueueCheck
import ee.nano.sync.syncBacklog
import ee.nano.util.AppLog
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import ee.nano.util.IosLogSink
import kotlinx.coroutines.runBlocking
import org.koin.core.Koin
import org.koin.core.KoinApplication
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import org.koin.core.qualifier.named
import org.koin.dsl.module

internal fun iosRuntimeModule() = module {
    single<IDiaryDatabaseOpener> { IosDiaryDatabaseOpener(database = { get() }, io = get(IO_DISPATCHER)) }
    single<IMedicationReminderScheduler> {
        IosMedicationReminderScheduler(
            sources = IosReminderSources(
                medications = get(),
                personCache = get(),
                profile = get(),
            ),
            opener = get(),
            database = { get() },
            clock = get(),
            scope = get(),
            stores = IosReminderStores(
                fireLog = get(named(REMINDER_FIRE_LOG_PREFS)),
                planStore = UserDefaultsStore(IOS_REMINDER_PLAN_PREFS),
            ),
        )
    }
    single<InstallRecord> { IosInstallRecord() }
    single<SystemNotificationPlatform> { IosSystemNotificationPlatform() }
    single<ReminderSyncInstallState> { IosReminderSyncInstallState(marker = get()) }
    includes(syncModule(::iosRestoredQueueCheck))

    single {
        val syncAuth = get<SyncAuthState>()
        val children = get<LinkedChildrenData>()
        val dependents = get<DependentsData>()
        val scheduler = get<IMedicationReminderScheduler>() as? IosMedicationReminderScheduler
        IosBackgroundSync(
            scope = get(),
            backlog = syncBacklog(syncAuth = syncAuth, profileStore = get(), outbox = get(), pendingCleanups = get()),
            drains = listOf(get<OutboxFlusher>(), get<PendingRemoteCleanupFlusher>()),
            awaitReady = { awaitBackgroundSyncReady(syncAuth, children, dependents) },
            reminders = IosBackgroundSync.Reminders(
                planned = { scheduler?.hasPlannedReminders() == true },
                replan = { rescheduleAfterBoot() },
            ),
        )
    }
}

@OptIn(ExperimentalAtomicApi::class)
fun startIosRuntime(flags: BuildFlags): KoinApplication {
    AppLog.install(debug = flags.debug, sink = IosLogSink)
    installFirestoreErrorCodes()
    val databaseExisted = iosDiaryDatabaseExists()
    val application = initKoin(iosPlatformModule(flags), iosRuntimeModule(), viewModelModule)
    if (runtimeStarted.compareAndSet(false, true)) {
        val koin = application.koin
        firstLaunchSignOut(koin, databaseExisted).run()
        koin.get<SyncService>()
        koin.get<OutboxFlusher>().start()
        koin.get<PendingRemoteCleanupFlusher>().start()
        koin.get<IdentitySwitchTidyUp>().start(koin.get())
        val clock = koin.get<IClock>()
        koin.get<SyncMedicationStatusesUseCase>().startDaily(scope = koin.get(), today = { DateUtils.today(clock) })
        IosReminderNotifications.install(koin)
        koin.get<IosBackgroundSync>().install()
    }
    return application
}

private fun firstLaunchSignOut(koin: Koin, databaseExisted: Boolean): FirstLaunchSignOut {
    val firebase = koin.get<IFirebaseProvider>()
    return FirstLaunchSignOut(
        databaseExisted = databaseExisted,
        hasSession = { firebase.isAvailable && firebase.auth.currentUser != null },
        signOut = { runBlocking { firebase.auth.signOut() } },
    )
}

@OptIn(ExperimentalAtomicApi::class)
private val runtimeStarted = AtomicBoolean(false)
