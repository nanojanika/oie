package ee.nano.di.metro

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import ee.nano.app.BuildFlags
import ee.nano.data.local.DatabaseBuilderFactory
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.KeyValueStore
import ee.nano.data.local.KeyValueYearFillLedger
import ee.nano.data.local.MeasuredPollenCache
import ee.nano.data.local.MeasuredPollenYearFillSetup
import ee.nano.data.local.MedicationDao
import ee.nano.data.local.NoBackupDirectory
import ee.nano.data.local.RecordedPollenStations
import ee.nano.data.local.RoomMeasuredPollenCache
import ee.nano.data.local.SeededMeasuredPollenCache
import ee.nano.data.local.SqlLoggingDriver
import ee.nano.data.local.SymptomDao
import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.KtorPollenApiService
import ee.nano.data.remote.KtorPollenForecastApiService
import ee.nano.data.remote.OpenMeteoRemoteDataSource
import ee.nano.data.remote.PollenApiService
import ee.nano.data.remote.PollenForecastApiService
import ee.nano.data.remote.PollenRepository
import ee.nano.data.remote.buildHttpClient
import ee.nano.data.repository.CacheFileSystem
import ee.nano.data.repository.CsvFilePlatform
import ee.nano.data.repository.CsvFileWriterImpl
import ee.nano.data.repository.DayMarkRepositoryImpl
import ee.nano.data.repository.DiaryEntryRepositoryImpl
import ee.nano.data.repository.LocalDataWipeImpl
import ee.nano.data.repository.MedicationRepositoryImpl
import ee.nano.data.repository.OutboxRepositoryImpl
import ee.nano.data.repository.PendingCleanupRepositoryImpl
import ee.nano.data.repository.PendingExportFileStoreImpl
import ee.nano.data.repository.PollenForecastRepository
import ee.nano.data.repository.SelectedContextRepositoryImpl
import ee.nano.data.repository.StudyVariantRepositoryImpl
import ee.nano.data.repository.SymptomCatalogRepositoryImpl
import ee.nano.domain.repository.ICsvFileWriter
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IMedicationCatalog
import ee.nano.domain.repository.IMedicationCourses
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IMedicationTakenLogs
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IPendingExportFileStore
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IPollenForecastRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.IStudyVariantRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.usecase.DayWriteLocks
import ee.nano.domain.repository.MedicationChangeSignal
import ee.nano.util.IClock
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

const val OPEN_METEO = "openMeteo"

@BindingContainer
@ContributesTo(AppScope::class)
object DatabaseBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun provideNoBackupDirectory(context: PlatformContext): NoBackupDirectory = platformNoBackupDirectory(context)

    @Provides
    @SingleIn(AppScope::class)
    fun provideDiaryDatabase(factory: DatabaseBuilderFactory, flags: BuildFlags): DiaryDatabase =
        DiaryDatabase.buildDatabase(factory.builder(), if (flags.debug) SqlLoggingDriver(factory.driver()) else factory.driver())

    @Provides
    @SingleIn(AppScope::class)
    fun provideDiaryDao(database: DiaryDatabase): DiaryDao = database.diaryDao()

    @Provides
    @SingleIn(AppScope::class)
    fun provideSymptomDao(database: DiaryDatabase): SymptomDao = database.symptomDao()

    @Provides
    @SingleIn(AppScope::class)
    fun provideMedicationDao(database: DiaryDatabase): MedicationDao = database.medicationDao()

    @Provides
    @SingleIn(AppScope::class)
    fun provideMeasuredPollenCache(
        database: DiaryDatabase,
        clock: IClock,
        @Named(DEFAULT_DISPATCHER) parsing: CoroutineDispatcher,
    ): MeasuredPollenCache =
        SeededMeasuredPollenCache(RoomMeasuredPollenCache(database.measuredPollenDao(), clock), database.measuredPollenDao(), clock, parsing)

    @Provides
    @SingleIn(AppScope::class)
    fun provideMeasuredPollenYearFillSetup(
        database: DiaryDatabase,
        savedCopy: MeasuredPollenCache,
        profile: IUserProfileRepository,
        @Named(UserProfileStore.PREFS_NAME) prefs: KeyValueStore,
    ): MeasuredPollenYearFillSetup =
        MeasuredPollenYearFillSetup(
            savedCopy,
            RecordedPollenStations(database.diaryDao(), profile),
            KeyValueYearFillLedger(prefs),
            everyStation = true
        )
}

@BindingContainer
@ContributesTo(AppScope::class)
object RemoteBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun provideHttpClient(engine: HttpClientEngine, flags: BuildFlags): HttpClient = buildHttpClient(engine, flags.debug)

    @Provides
    @SingleIn(AppScope::class)
    fun providePollenApiService(client: HttpClient): PollenApiService = KtorPollenApiService(client)

    @Provides
    @SingleIn(AppScope::class)
    @Named(OPEN_METEO)
    fun provideForecastApiService(client: HttpClient): PollenForecastApiService = KtorPollenForecastApiService(client)

    @Provides
    @SingleIn(AppScope::class)
    fun provideOpenMeteoRemoteDataSource(
        @Named(OPEN_METEO) apiService: PollenForecastApiService,
        clock: IClock,
    ): OpenMeteoRemoteDataSource = OpenMeteoRemoteDataSource(apiService = apiService, clock = clock)
}

@Suppress("TooManyFunctions")
@BindingContainer
@ContributesTo(AppScope::class)
object RepositoryBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun providePollenRepository(
        api: PollenApiService,
        clock: IClock,
        scope: CoroutineScope,
        @Named(IO_DISPATCHER) io: CoroutineDispatcher,
        yearFill: MeasuredPollenYearFillSetup,
    ): IPollenRepository =
        PollenRepository(api = api, clock = clock, scope = scope, ioDispatcher = io, savedCopy = yearFill.savedCopy, yearFillSetup = yearFill)

    @Provides
    @SingleIn(AppScope::class)
    fun providePollenForecastRepository(
        dataSource: OpenMeteoRemoteDataSource,
        clock: IClock,
        scope: CoroutineScope,
    ): PollenForecastRepository = PollenForecastRepository(dataSource = dataSource, clock = clock, scope = scope)

    @Provides
    fun bindPollenForecastRepository(repository: PollenForecastRepository): IPollenForecastRepository = repository

    @Provides
    @SingleIn(AppScope::class)
    fun provideDiaryEntryRepository(dao: DiaryDao): IDiaryEntryRepository = DiaryEntryRepositoryImpl(dao = dao)

    @Provides
    @SingleIn(AppScope::class)
    fun provideSymptomCatalogRepository(dao: SymptomDao): ISymptomCatalogRepository = SymptomCatalogRepositoryImpl(dao)

    @Provides
    @SingleIn(AppScope::class)
    fun provideDayMarkRepository(dao: DiaryDao): IDayMarkRepository = DayMarkRepositoryImpl(dao = dao)

    @Provides
    @SingleIn(AppScope::class)
    fun providePendingCleanupRepository(dao: DiaryDao): IPendingCleanupRepository = PendingCleanupRepositoryImpl(dao)

    @Provides
    @SingleIn(AppScope::class)
    fun provideOutboxRepository(dao: DiaryDao): IOutboxRepository = OutboxRepositoryImpl(dao)

    @Provides
    @SingleIn(AppScope::class)
    fun provideLocalDataWipe(dao: DiaryDao): ILocalDataWipe = LocalDataWipeImpl(dao)

    @Provides
    @SingleIn(AppScope::class)
    fun provideSelectedContextRepository(profileStore: IUserProfileRepository, clock: IClock): ISelectedContextRepository =
        SelectedContextRepositoryImpl(profileStore, clock)

    @Provides
    @SingleIn(AppScope::class)
    fun providePendingExportFileStore(
        files: CacheFileSystem,
        @Named(IO_DISPATCHER) io: CoroutineDispatcher,
    ): IPendingExportFileStore = PendingExportFileStoreImpl(files = files, io = io)

    @Provides
    @SingleIn(AppScope::class)
    fun provideCsvFileWriter(
        files: CacheFileSystem,
        platform: CsvFilePlatform,
        @Named(IO_DISPATCHER) io: CoroutineDispatcher,
    ): ICsvFileWriter = CsvFileWriterImpl(files = files, platform = platform, io = io)

    @Provides
    @SingleIn(AppScope::class)
    fun provideDayWriteLocks(): DayWriteLocks = DayWriteLocks()
}

@BindingContainer
@ContributesTo(AppScope::class)
object ProfileBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun provideUserProfileStore(@Named(UserProfileStore.PREFS_NAME) prefs: KeyValueStore): UserProfileStore =
        UserProfileStore(prefs)

    @Provides
    fun bindUserProfileRepository(store: UserProfileStore): IUserProfileRepository = store

    @Provides
    fun bindPersonCacheRepository(store: UserProfileStore): IPersonCacheRepository = store

    @Provides
    fun bindSyncProfileStore(store: UserProfileStore): ISyncProfileStore = store

    @Provides
    @SingleIn(AppScope::class)
    fun provideStudyVariantRepository(
        @Named(UserProfileStore.PREFS_NAME) prefs: KeyValueStore,
        flags: BuildFlags,
    ): IStudyVariantRepository = StudyVariantRepositoryImpl(prefs, switchable = flags.debug)
}

@BindingContainer
@ContributesTo(AppScope::class)
object MedicationBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun provideMedicationRepository(dao: MedicationDao): MedicationRepositoryImpl = MedicationRepositoryImpl(dao = dao)

    @Provides
    fun bindMedicationRepository(repository: MedicationRepositoryImpl): IMedicationRepository = repository

    @Provides
    fun bindMedicationCatalog(repository: MedicationRepositoryImpl): IMedicationCatalog = repository

    @Provides
    fun bindMedicationCourses(repository: MedicationRepositoryImpl): IMedicationCourses = repository

    @Provides
    fun bindMedicationTakenLogs(repository: MedicationRepositoryImpl): IMedicationTakenLogs = repository

    @Provides
    @SingleIn(AppScope::class)
    fun provideMedicationChangeSignal(): MedicationChangeSignal = MedicationChangeSignal()
}
