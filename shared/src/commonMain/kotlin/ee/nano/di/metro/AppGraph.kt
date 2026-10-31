package ee.nano.di.metro

import androidx.lifecycle.ViewModel
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.createGraphFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.MetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelGraph
import ee.nano.app.BuildFlags
import ee.nano.data.local.DatabaseBuilderFactory
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.MedicationDao
import ee.nano.data.local.SymptomDao
import ee.nano.data.remote.OpenMeteoRemoteDataSource
import ee.nano.data.remote.PollenApiService
import ee.nano.data.remote.PollenForecastApiService
import ee.nano.data.repository.PollenForecastRepository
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
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.usecase.DayWriteLocks
import ee.nano.notification.MedicationChangeSignal
import io.ktor.client.HttpClient
import ee.nano.data.local.KeyValueStore
import ee.nano.data.local.UserProfileStore
import ee.nano.data.repository.CacheFileSystem
import ee.nano.data.repository.CsvFilePlatform
import ee.nano.domain.repository.IAnalysisRunner
import ee.nano.notification.InstallReplanMarker
import ee.nano.notification.REMINDER_FIRE_LOG_PREFS
import ee.nano.util.IClock
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.reflect.KClass

@DependencyGraph(AppScope::class)
interface AppGraph : ViewModelGraph {

    val clock: IClock
    val buildFlags: BuildFlags
    @Named(IO_DISPATCHER) val ioDispatcher: CoroutineDispatcher
    @Named(DEFAULT_DISPATCHER) val defaultDispatcher: CoroutineDispatcher
    val analysisRunner: IAnalysisRunner
    val applicationScope: CoroutineScope
    val databaseBuilderFactory: DatabaseBuilderFactory
    @Named(UserProfileStore.PREFS_NAME) val profilePrefs: KeyValueStore
    @Named(REMINDER_FIRE_LOG_PREFS) val reminderFireLogPrefs: KeyValueStore
    val cacheFileSystem: CacheFileSystem
    val csvFilePlatform: CsvFilePlatform
    val installReplanMarker: InstallReplanMarker
    val httpClientEngine: HttpClientEngine

    val diaryDatabase: DiaryDatabase
    val diaryDao: DiaryDao
    val symptomDao: SymptomDao
    val medicationDao: MedicationDao
    val httpClient: HttpClient
    val pollenApiService: PollenApiService
    @Named(OPEN_METEO) val forecastApiService: PollenForecastApiService
    val openMeteoRemoteDataSource: OpenMeteoRemoteDataSource
    val pollenRepository: IPollenRepository
    val pollenForecastRepository: PollenForecastRepository
    val pollenForecastRepositoryRole: IPollenForecastRepository
    val diaryEntryRepository: IDiaryEntryRepository
    val symptomCatalogRepository: ISymptomCatalogRepository
    val dayMarkRepository: IDayMarkRepository
    val pendingCleanupRepository: IPendingCleanupRepository
    val outboxRepository: IOutboxRepository
    val localDataWipe: ILocalDataWipe
    val selectedContextRepository: ISelectedContextRepository
    val pendingExportFileStore: IPendingExportFileStore
    val csvFileWriter: ICsvFileWriter
    val dayWriteLocks: DayWriteLocks
    val userProfileStore: UserProfileStore
    val userProfileRepository: IUserProfileRepository
    val personCacheRepository: IPersonCacheRepository
    val syncProfileStore: ISyncProfileStore
    val medicationRepository: IMedicationRepository
    val medicationCatalog: IMedicationCatalog
    val medicationCourses: IMedicationCourses
    val medicationTakenLogs: IMedicationTakenLogs
    val medicationChangeSignal: MedicationChangeSignal

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(@Provides context: PlatformContext, @Provides flags: BuildFlags): AppGraph
    }
}

const val IO_DISPATCHER = "io"

const val DEFAULT_DISPATCHER = "default"

@Inject
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class AppViewModelFactory(
    override val viewModelProviders: Map<KClass<out ViewModel>, () -> ViewModel>,
    override val assistedFactoryProviders: Map<KClass<out ViewModel>, () -> ViewModelAssistedFactory>,
    override val manualAssistedFactoryProviders: Map<KClass<out ManualViewModelAssistedFactory>, () -> ManualViewModelAssistedFactory>,
) : MetroViewModelFactory()

fun createAppGraph(context: PlatformContext, flags: BuildFlags): AppGraph =
    createGraphFactory<AppGraph.Factory>().create(context, flags)

@OptIn(ExperimentalAtomicApi::class)
fun initAppGraph(context: PlatformContext, flags: BuildFlags): AppGraph {
    processGraph.load()?.let { return it }
    val created = createAppGraph(context, flags)
    return if (processGraph.compareAndSet(null, created)) created else checkNotNull(processGraph.load())
}

@OptIn(ExperimentalAtomicApi::class)
val appGraph: AppGraph
    get() = checkNotNull(processGraph.load()) { "initAppGraph() has not run" }

@OptIn(ExperimentalAtomicApi::class)
private val processGraph = AtomicReference<AppGraph?>(null)
