package ee.nano.di

import android.content.Context
import androidx.work.Configuration
import androidx.work.WorkManager
import ee.nano.domain.repository.IDiaryDatabaseOpener
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.sync.*
import ee.nano.notification.AndroidReminderSyncInstallState
import ee.nano.notification.DiaryDatabaseOpenerImpl
import ee.nano.notification.InstallReplanMarker
import ee.nano.notification.MedicationReminderScheduler
import ee.nano.notification.ReminderSyncInstallState
import ee.nano.notification.NotificationChannels
import ee.nano.app.BuildFlags
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.usecase.SyncMedicationStatusesUseCase
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import ee.nano.sync.*
import org.koin.core.Koin
import org.koin.core.KoinApplication
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import java.io.File

fun androidRuntimeModule(context: Context) = module {
    val appContext = context.applicationContext

    single<IDiaryDatabaseOpener> { DiaryDatabaseOpenerImpl(context = appContext, io = get(IO_DISPATCHER)) }
    singleOf(::MedicationReminderScheduler) { bind<IMedicationReminderScheduler>() }

    single<InstallRecord> { NoBackupInstallRecord(appContext) }
    single<SystemNotificationPlatform> { AndroidSystemNotificationPlatform(appContext) }
    single<ReminderSyncInstallState> { AndroidReminderSyncInstallState(context = appContext, marker = get()) }

    includes(syncModule { markerName -> restoredQueueCheck(appContext, markerName) })

    single {
        val syncAuth = get<SyncAuthState>()
        val children = get<LinkedChildrenData>()
        val dependents = get<DependentsData>()
        val scheduler = get<SyncBacklogScheduler>()
        SyncWorkerFactory(
            drains = listOf(get<OutboxFlusher>(), get<PendingRemoteCleanupFlusher>()),
            awaitReady = { awaitSyncReady(syncAuth, children, dependents) },
            stopSafetyNet = scheduler::stopPeriodic,
        )
    }
    single {
        SyncBacklogScheduler(
            scope = get(),
            syncAuth = get(),
            profileStore = get(),
            outbox = get(),
            pendingCleanups = get(),
            workManager = { WorkManager.getInstance(appContext) },
        )
    }
}

internal fun restoredQueueCheck(context: Context, markerName: String): RestoredQueueCheck {
    val marker = File(context.noBackupFilesDir, markerName)
    return RestoredQueueCheck(marker::exists, { marker.createNewFile() }, { firstInstallTime(context) })
}

fun androidWorkManagerConfiguration(koin: Koin?): Configuration =
    Configuration.Builder().apply {
        koin?.getOrNull<SyncWorkerFactory>()?.let(::setWorkerFactory)
    }.build()

fun startAndroidRuntime(context: Context, flags: BuildFlags): KoinApplication {
    val appContext = context.applicationContext
    installFirestoreErrorCodes()
    val application = initKoin(
        androidPlatformModule(appContext, flags),
        androidRuntimeModule(appContext),
        viewModelModule,
    ) { androidContext(appContext) }
    val koin = application.koin
    koin.get<SyncService>()
    koin.get<OutboxFlusher>().start()
    koin.get<PendingRemoteCleanupFlusher>().start()
    koin.get<IdentitySwitchTidyUp>().start(koin.get())
    koin.get<SyncBacklogScheduler>().start()
    val clock = koin.get<IClock>()
    koin.get<SyncMedicationStatusesUseCase>().startDaily(scope = koin.get(), today = { DateUtils.today(clock) })
    NotificationChannels.refresh(appContext, koin.get<IUserProfileRepository>().getLanguage())
    return application
}
