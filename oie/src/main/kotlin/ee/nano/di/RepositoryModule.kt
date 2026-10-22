package ee.nano.di

import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.OieRepository
import ee.nano.data.repository.AndroidCsvFilePlatform
import ee.nano.data.repository.CsvFileWriterImpl
import ee.nano.data.repository.DayMarkRepositoryImpl
import ee.nano.data.repository.DiaryEntryRepositoryImpl
import ee.nano.data.repository.EffectivenessEvidenceRepositoryImpl
import ee.nano.data.repository.LocalDataWipeImpl
import ee.nano.data.repository.MedicationRepositoryImpl
import ee.nano.data.repository.OutboxRepositoryImpl
import ee.nano.data.repository.PendingCleanupRepositoryImpl
import ee.nano.data.repository.PendingExportFileStoreImpl
import ee.nano.data.repository.OieForecastRepository
import ee.nano.data.repository.SelectedContextRepositoryImpl
import ee.nano.data.repository.SymptomCatalogRepositoryImpl
import ee.nano.domain.repository.*
import ee.nano.domain.sync.*
import ee.nano.domain.usecase.DayWriteLocks
import ee.nano.domain.usecase.PersonRecordsReader
import ee.nano.notification.MedicationReminderScheduler
import ee.nano.sync.AccountDeletionGuard
import ee.nano.sync.AccountDeletionMarker
import ee.nano.sync.DeletedMarksBackup
import ee.nano.sync.DeletedMarksWriteBack
import ee.nano.sync.FirestoreMissingMarksWriter
import ee.nano.sync.FirebaseProviderImpl
import ee.nano.sync.IFirebaseProvider
import ee.nano.sync.FirestoreDependentAdoption
import ee.nano.sync.IdentitySwitchTidyUp
import ee.nano.sync.TidyUpQueues
import ee.nano.sync.LocalPersonCopyRemoval
import ee.nano.sync.OutboxFlusher
import ee.nano.sync.OUTBOX_CHECKED_MARKER
import ee.nano.sync.PendingRemoteCleanupFlusher
import ee.nano.sync.RemoteWriteOrder
import ee.nano.sync.RestoredQueueCheck
import ee.nano.sync.TOMBSTONES_CHECKED_MARKER
import ee.nano.sync.SyncBacklogScheduler
import ee.nano.sync.SyncReadinessSource
import ee.nano.sync.SyncWorkerFactory
import ee.nano.sync.awaitSyncReady
import ee.nano.sync.firstInstallTime
import ee.nano.sync.SyncService
import androidx.work.WorkManager
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.bind
import org.koin.dsl.binds
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.binds
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import java.io.File

val repositoryModule = module {

    single<IOieRepository> { OieRepository(api = get(), clock = get(), scope = get(), ioDispatcher = get(IO_DISPATCHER)) }

    single { OieForecastRepository(dataSource = get(), clock = get(), scope = get()) } bind IOieForecastRepository::class

    single<IDiaryEntryRepository> { DiaryEntryRepositoryImpl(dao = get()) }

    singleOf(::SymptomCatalogRepositoryImpl) { bind<ISymptomCatalogRepository>() }

    single<IDayMarkRepository> { DayMarkRepositoryImpl(dao = get()) }

    singleOf(::PendingCleanupRepositoryImpl) { bind<IPendingCleanupRepository>() }

    singleOf(::OutboxRepositoryImpl) { bind<IOutboxRepository>() }

    singleOf(::LocalDataWipeImpl) { bind<ILocalDataWipe>() }

    singleOf(::FirebaseProviderImpl) { bind<IFirebaseProvider>() }

    single { RemoteWriteOrder() }
    single {
        SyncService(
            context = androidContext(), scope = get(), profileStore = get(), medications = get(), localDataWipe = get(),
            reminders = get(), firebase = get(), pendingCleanups = get(), ioDispatcher = get(IO_DISPATCHER), clock = get(),
            writeOrder = get(), accountDeletionGuard = get(), outbox = get()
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

    singleOf(::SelectedContextRepositoryImpl) { bind<ISelectedContextRepository>() }

    single<IPendingExportFileStore> { PendingExportFileStoreImpl(cacheDir = androidContext().cacheDir, io = get(IO_DISPATCHER)) }

    single<ICsvFileWriter> {
        CsvFileWriterImpl(cacheDir = androidContext().cacheDir, platform = AndroidCsvFilePlatform(androidContext()), io = get(IO_DISPATCHER))
    }

    singleOf(::DayWriteLocks)

    single {
        val contextRepo = get<ISelectedContextRepository>()
        RemoteWriteRouter(
            syncAuth = get(), diaryWrites = get(), medicationWrites = get(), profileStore = get(), personCache = get(),
            ownRemoteData = get(), linkedChildrenData = get(), dependentsData = get(), listenerSettlement = get(),
            remoteDeletes = get(), symptomCatalog = get(),
            currentStationId = { contextRepo.selectedContext.value.station.id }, clock = get()
        )
    }
    single {
        val context = androidContext()
        PendingRemoteCleanupFlusher(
            scope = get(), pendingCleanups = get(), diaryEntries = get(), symptomCatalog = get(), dayMarks = get(),
            diaryWrites = get(), medicationWrites = get(), syncAuth = get(), profileStore = get(), ownRemoteData = get(),
            linkedChildrenData = get(), dependentsData = get(), stamps = get(),
            restoreCheck = RestoredQueueCheck({ File(context.noBackupFilesDir, TOMBSTONES_CHECKED_MARKER) }, { firstInstallTime(context) }),
            writeOrder = get(), deletionGuard = get()
        )
    } bind RemoteCleanupFlush::class
    single<RemoteDeleteQueue> { get<PendingRemoteCleanupFlusher>().remoteDeletes }
    single {
        val context = androidContext()
        OutboxFlusher(
            scope = get(), outbox = get(), diaryEntries = get(), symptomCatalog = get(), medications = get(), diaryWrites = get(),
            medicationWrites = get(), syncAuth = get(), profileStore = get(), linkedChildrenData = get(), dependentsData = get(),
            stamps = get(), restoreCheck = RestoredQueueCheck({ File(context.noBackupFilesDir, OUTBOX_CHECKED_MARKER) }, { firstInstallTime(context) }),
            reminders = get(), statusQueue = get(), clock = get(), deletionGuard = get()
        )
    } bind OutboxFlush::class

    single {
        IdentitySwitchTidyUp(
            syncAuth = get(), profileStore = get(), outbox = get(),
            childCopies = LocalPersonCopyRemoval(reminders = get(), localDataWipe = get()),
            adoption = FirestoreDependentAdoption(firebase = get()),
            queues = TidyUpQueues(
                outboxFlush = get(), deletionGuard = get(),
                deletedMarks = get<AccountDeletionGuard>().let { guard ->
                    val profiles = get<ISyncProfileStore>()
                    DeletedMarksWriteBack(guard.deletedMarks, guard, FirestoreMissingMarksWriter(firebase = get()), profiles::dependentsToAdopt)
                },
            )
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
            stopSafetyNet = scheduler::stopPeriodic
        )
    }
    single {
        val context = androidContext()
        SyncBacklogScheduler(
            scope = get(), syncAuth = get(), profileStore = get(), outbox = get(), pendingCleanups = get(),
            workManager = { WorkManager.getInstance(context) }
        )
    }
}

val profileModule = module {
    singleOf(::UserProfileStore) { binds(listOf(IUserProfileRepository::class, IPersonCacheRepository::class, ISyncProfileStore::class)) }
}

val reminderModule = module {
    single {
        val noBackup = androidContext().noBackupFilesDir
        AccountDeletionGuard(
            marker = AccountDeletionMarker(File(noBackup, AccountDeletionMarker.FILE_NAME)),
            deletedMarks = DeletedMarksBackup(File(noBackup, DeletedMarksBackup.DIR_NAME)),
        )
    }
    single {
        MedicationReminderScheduler(
            context = androidContext(), medications = get(), personCache = get(), clock = get(), scope = get(),
            deletionGuard = get()
        )
    } bind IMedicationReminderScheduler::class
}

val medicationModule = module {
    single<IMedicationRepository> { MedicationRepositoryImpl(dao = get()) } binds arrayOf(
        IMedicationCatalog::class, IMedicationCourses::class, IMedicationTakenLogs::class,
    )
}
