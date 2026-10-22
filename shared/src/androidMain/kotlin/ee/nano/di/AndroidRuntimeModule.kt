package ee.nano.di

import android.content.Context
import androidx.work.Configuration
import androidx.work.WorkManager
import ee.nano.data.repository.EffectivenessEvidenceRepositoryImpl
import ee.nano.domain.repository.IDiaryDatabaseOpener
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.sync.*
import ee.nano.domain.usecase.PersonRecordsReader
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
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.binds
import org.koin.dsl.module
import java.io.File

fun androidRuntimeModule(context: Context) = module {
    val appContext = context.applicationContext

    single<IDiaryDatabaseOpener> { DiaryDatabaseOpenerImpl(appContext, get(IO_DISPATCHER)) }
    singleOf(::MedicationReminderScheduler) { bind<IMedicationReminderScheduler>() }

    single<InstallRecord> { NoBackupInstallRecord(appContext) }
    single<SystemNotificationPlatform> { AndroidSystemNotificationPlatform(appContext) }
    single<ReminderSyncInstallState> { AndroidReminderSyncInstallState(appContext, get()) }

    singleOf(::FirebaseProviderImpl) { bind<IFirebaseProvider>() }
    single { RemoteWriteOrder() }
    single {
        SyncService(
            scope = get(),
            profileStore = get(),
            medications = get(),
            localDataWipe = get(),
            reminders = get(),
            firebase = get(),
            installRecord = get(),
            systemNotifications = get(),
            reminderInstallState = get(),
            pendingCleanups = get(),
            ioDispatcher = get(IO_DISPATCHER),
            clock = get(),
            writeOrder = get(),
        )
    } binds arrayOf(
        SyncAuthState::class,
        OwnRemoteData::class,
        LinkedChildrenData::class,
        DependentsData::class,
        LinkedParentsData::class,
        ListenerSettlement::class,
        RelationsState::class,
        RelationCommands::class,
        DiaryRemoteWrites::class,
        MedicationRemoteWrites::class,
        AccountCommands::class,
        RemoteStamps::class,
    )

    factoryOf(::PersonRecordsReader)
    factoryOf(::SyncReadinessSource)
    singleOf(::EffectivenessEvidenceRepositoryImpl) { bind<IEffectivenessEvidenceRepository>() }

    single {
        val contextRepo = get<ISelectedContextRepository>()
        RemoteWriteRouter(
            syncAuth = get(),
            diaryWrites = get(),
            medicationWrites = get(),
            profileStore = get(),
            personCache = get(),
            ownRemoteData = get(),
            linkedChildrenData = get(),
            dependentsData = get(),
            listenerSettlement = get(),
            remoteDeletes = get(),
            symptomCatalog = get(),
            currentStationId = { contextRepo.selectedContext.value.station.id },
            clock = get(),
        )
    }

    single {
        PendingRemoteCleanupFlusher(
            scope = get(),
            pendingCleanups = get(),
            diaryEntries = get(),
            symptomCatalog = get(),
            dayMarks = get(),
            diaryWrites = get(),
            medicationWrites = get(),
            syncAuth = get(),
            profileStore = get(),
            ownRemoteData = get(),
            linkedChildrenData = get(),
            dependentsData = get(),
            stamps = get(),
            restoreCheck = restoredQueueCheck(appContext, TOMBSTONES_CHECKED_MARKER),
            writeOrder = get(),
        )
    } bind RemoteCleanupFlush::class
    single<RemoteDeleteQueue> { get<PendingRemoteCleanupFlusher>().remoteDeletes }

    single {
        OutboxFlusher(
            scope = get(),
            outbox = get(),
            diaryEntries = get(),
            symptomCatalog = get(),
            medications = get(),
            diaryWrites = get(),
            medicationWrites = get(),
            syncAuth = get(),
            profileStore = get(),
            linkedChildrenData = get(),
            dependentsData = get(),
            stamps = get(),
            restoreCheck = restoredQueueCheck(appContext, OUTBOX_CHECKED_MARKER),
            reminders = get(),
            statusQueue = get(),
            clock = get(),
        )
    } bind OutboxFlush::class

    single {
        IdentitySwitchTidyUp(
            syncAuth = get(),
            profileStore = get(),
            outbox = get(),
            childCopies = LocalPersonCopyRemoval(reminders = get(), localDataWipe = get()),
            adoption = FirestoreDependentAdoption(firebase = get()),
            outboxFlush = get(),
        )
    }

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

private fun restoredQueueCheck(context: Context, markerName: String): RestoredQueueCheck {
    val marker = File(context.noBackupFilesDir, markerName)
    return RestoredQueueCheck(marker::exists, { marker.createNewFile() }, { firstInstallTime(context) })
}

fun androidWorkManagerConfiguration(koin: Koin?): Configuration =
    Configuration.Builder().apply {
        koin?.getOrNull<SyncWorkerFactory>()?.let(::setWorkerFactory)
    }.build()

fun startAndroidRuntime(context: Context, flags: BuildFlags): KoinApplication {
    val appContext = context.applicationContext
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
    koin.get<SyncMedicationStatusesUseCase>().startDaily(koin.get(), today = { DateUtils.today(clock) })
    NotificationChannels.refresh(appContext, koin.get<IUserProfileRepository>().getLanguage())
    return application
}
