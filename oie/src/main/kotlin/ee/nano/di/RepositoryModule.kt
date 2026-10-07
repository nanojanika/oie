package ee.nano.di

import ee.nano.data.local.MedicationDao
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
import ee.nano.notification.MedicationReminderSchedulerImpl
import ee.nano.sync.FirebaseProviderImpl
import ee.nano.sync.IFirebaseProvider
import ee.nano.sync.OutboxFlusher
import ee.nano.sync.PendingRemoteCleanupFlusher
import ee.nano.sync.SyncBacklogScheduler
import ee.nano.sync.SyncWorkerFactory
import ee.nano.sync.awaitSyncReady
import ee.nano.sync.SyncService
import androidx.work.WorkManager
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.bind
import org.koin.dsl.binds
import org.koin.dsl.module

val repositoryModule = module {

    single<IOieRepository> { OieRepository(get(), get()) }

    single { OieForecastRepository(get<ee.nano.data.remote.OpenMeteoRemoteDataSource>(), get(), scope = get()) } bind IOieForecastRepository::class

    single<IDiaryEntryRepository> { DiaryEntryRepositoryImpl(get()) }

    single<ISymptomCatalogRepository> { SymptomCatalogRepositoryImpl(get()) }

    single<IDayMarkRepository> { DayMarkRepositoryImpl(get()) }

    single<IPendingCleanupRepository> { PendingCleanupRepositoryImpl(get()) }

    single<IOutboxRepository> { OutboxRepositoryImpl(get()) }

    single<ILocalDataWipe> { LocalDataWipeImpl(get()) }

    single<IFirebaseProvider> { FirebaseProviderImpl(androidContext()) }

    single { SyncService(androidContext(), get(), get(), get(), get(), get(), get(), get(), ioDispatcher = get(IO_DISPATCHER)) } binds arrayOf(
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
    )

    single<IEffectivenessEvidenceRepository> {
        EffectivenessEvidenceRepositoryImpl(get(), get(), get(), get(), get(), get())
    }

    single<ISelectedContextRepository> { SelectedContextRepositoryImpl(get()) }

    single<IMedicationReminderScheduler> { MedicationReminderSchedulerImpl(androidContext()) }

    single<IPendingExportFileStore> { PendingExportFileStoreImpl(androidContext().cacheDir, get(IO_DISPATCHER)) }

    single<ICsvFileWriter> {
        CsvFileWriterImpl(androidContext().cacheDir, AndroidCsvFilePlatform(androidContext()), get(IO_DISPATCHER))
    }

    single {
        val contextRepo = get<ISelectedContextRepository>()
        RemoteWriteRouter(
            get(), get(), get(), get(), get(), get(), get(), get(), get(), get(),
            currentStationId = { contextRepo.selectedContext.value.station.id }
        )
    }
    single {
        PendingRemoteCleanupFlusher(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get())
    } bind RemoteCleanupFlush::class
    single<RemoteDeleteQueue> { get<PendingRemoteCleanupFlusher>().remoteDeletes }
    single { OutboxFlusher(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) } bind OutboxFlush::class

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
        SyncBacklogScheduler(get(), get(), get(), get(), get(), workManager = { WorkManager.getInstance(context) })
    }
}

val profileModule = module {
    single { UserProfileStore(androidContext()) } binds arrayOf(IUserProfileRepository::class, IPersonCacheRepository::class)
}

val medicationModule = module {
    single<IMedicationRepository> { MedicationRepositoryImpl(get<MedicationDao>()) }
}
