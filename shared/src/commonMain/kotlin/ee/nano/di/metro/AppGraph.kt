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
import ee.nano.data.local.NoBackupDirectory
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
import ee.nano.domain.repository.IStudyVariantRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.usecase.DayWriteLocks
import ee.nano.domain.repository.MedicationChangeSignal
import io.ktor.client.HttpClient
import ee.nano.data.local.KeyValueStore
import ee.nano.data.local.UserProfileStore
import ee.nano.data.repository.CacheFileSystem
import ee.nano.data.repository.CsvFilePlatform
import ee.nano.domain.repository.IAnalysisRunner
import ee.nano.notification.InstallReplanMarker
import ee.nano.notification.REMINDER_FIRE_LOG_PREFS
import ee.nano.domain.repository.IDiaryDatabaseOpener
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.ListenerSettlement
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.OutboxFlush
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RelationCommands
import ee.nano.domain.sync.RelationsState
import ee.nano.domain.sync.RemoteCleanupFlush
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.RemoteStamps
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.usecase.BuildPersonExportBlockUseCase
import ee.nano.domain.usecase.ChangeQuickMarkUseCase
import ee.nano.domain.usecase.DeleteDiaryEntryUseCase
import ee.nano.domain.usecase.DeleteMedicationCourseUseCase
import ee.nano.domain.usecase.DeleteMedicationRecordUseCase
import ee.nano.domain.usecase.DeleteTakenLogsInRangeUseCase
import ee.nano.domain.usecase.EditDayMarkUseCase
import ee.nano.domain.usecase.EditSymptomCatalogUseCase
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.usecase.GetMergedPollenDataUseCase
import ee.nano.domain.usecase.LoadForecastMarkOverlaysUseCase
import ee.nano.domain.usecase.LoadMeasuredPollenUseCase
import ee.nano.domain.usecase.MarkMedicationTakenUseCase
import ee.nano.domain.usecase.PersonRecordsReader
import ee.nano.domain.usecase.SaveDiaryEntryUseCase
import ee.nano.domain.usecase.SaveMedicationCourseUseCase
import ee.nano.domain.usecase.SaveMedicationRecordUseCase
import ee.nano.domain.usecase.SyncMedicationStatusesUseCase
import ee.nano.domain.usecase.ToggleDayMarkUseCase
import ee.nano.domain.usecase.UpdateMeasuredDateUseCase
import ee.nano.domain.usecase.UpdateMedicationEntryUseCase
import ee.nano.notification.ReminderSyncInstallState
import ee.nano.sync.AccountDeletionGuard
import ee.nano.sync.IFirebaseProvider
import ee.nano.sync.IdentitySwitchTidyUp
import ee.nano.sync.InstallRecord
import ee.nano.sync.OutboxFlusher
import ee.nano.sync.PendingRemoteCleanupFlusher
import ee.nano.sync.RemoteWriteOrder
import ee.nano.sync.SyncReadinessSource
import ee.nano.sync.SyncService
import ee.nano.sync.SystemNotificationPlatform
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.reflect.KClass

@DependencyGraph(AppScope::class)
internal interface AppGraph : ViewModelGraph, PlatformAccessors {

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
    val studyVariantRepository: IStudyVariantRepository
    val medicationRepository: IMedicationRepository
    val medicationCatalog: IMedicationCatalog
    val medicationCourses: IMedicationCourses
    val medicationTakenLogs: IMedicationTakenLogs
    val medicationChangeSignal: MedicationChangeSignal

    val firebaseProvider: IFirebaseProvider
    val remoteWriteOrder: RemoteWriteOrder
    val accountDeletionGuard: AccountDeletionGuard
    val noBackupDirectory: NoBackupDirectory
    val syncService: SyncService
    val syncAuthState: SyncAuthState
    val ownRemoteData: OwnRemoteData
    val linkedChildrenData: LinkedChildrenData
    val dependentsData: DependentsData
    val linkedParentsData: LinkedParentsData
    val listenerSettlement: ListenerSettlement
    val relationsState: RelationsState
    val relationCommands: RelationCommands
    val diaryRemoteWrites: DiaryRemoteWrites
    val medicationRemoteWrites: MedicationRemoteWrites
    val accountCommands: AccountCommands
    val remoteStamps: RemoteStamps
    val personRecordsReader: PersonRecordsReader
    val syncReadinessSource: SyncReadinessSource
    val effectivenessEvidenceRepository: IEffectivenessEvidenceRepository
    val remoteWriteRouter: RemoteWriteRouter
    val pendingRemoteCleanupFlusher: PendingRemoteCleanupFlusher
    val remoteCleanupFlush: RemoteCleanupFlush
    val remoteDeleteQueue: RemoteDeleteQueue
    val outboxFlusher: OutboxFlusher
    val outboxFlush: OutboxFlush
    val identitySwitchTidyUp: IdentitySwitchTidyUp
    val medicationReminderScheduler: IMedicationReminderScheduler
    val diaryDatabaseOpener: IDiaryDatabaseOpener
    val installRecord: InstallRecord
    val systemNotificationPlatform: SystemNotificationPlatform
    val reminderSyncInstallState: ReminderSyncInstallState
    val restoredQueueChecks: RestoredQueueChecks
    val loadMeasuredPollenUseCase: LoadMeasuredPollenUseCase
    val saveDiaryEntryUseCase: SaveDiaryEntryUseCase
    val toggleDayMarkUseCase: ToggleDayMarkUseCase
    val saveMedicationCourseUseCase: SaveMedicationCourseUseCase
    val markMedicationTakenUseCase: MarkMedicationTakenUseCase
    val updateMedicationEntryUseCase: UpdateMedicationEntryUseCase
    val deleteMedicationCourseUseCase: DeleteMedicationCourseUseCase
    val saveMedicationRecordUseCase: SaveMedicationRecordUseCase
    val deleteMedicationRecordUseCase: DeleteMedicationRecordUseCase
    val deleteTakenLogsInRangeUseCase: DeleteTakenLogsInRangeUseCase
    val editDayMarkUseCase: EditDayMarkUseCase
    val changeQuickMarkUseCase: ChangeQuickMarkUseCase
    val deleteDiaryEntryUseCase: DeleteDiaryEntryUseCase
    val editSymptomCatalogUseCase: EditSymptomCatalogUseCase
    val syncMedicationStatusesUseCase: SyncMedicationStatusesUseCase
    val updateMeasuredDateUseCase: UpdateMeasuredDateUseCase
    val buildPersonExportBlockUseCase: BuildPersonExportBlockUseCase
    val getEffectivenessTimelineUseCase: GetEffectivenessTimelineUseCase
    val getMergedPollenDataUseCase: GetMergedPollenDataUseCase
    val loadForecastMarkOverlaysUseCase: LoadForecastMarkOverlaysUseCase
    val exportCsvUseCase: ExportCsvUseCase

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(@Provides context: PlatformContext, @Provides flags: BuildFlags, @Provides clock: IClock): AppGraph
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

internal fun createAppGraph(context: PlatformContext, flags: BuildFlags, clock: IClock = DefaultClock()): AppGraph =
    createGraphFactory<AppGraph.Factory>().create(context, flags, clock)

@OptIn(ExperimentalAtomicApi::class)
internal fun initAppGraph(context: PlatformContext, flags: BuildFlags): AppGraph {
    processGraph.load()?.let { return it }
    val created = createAppGraph(context, flags)
    return if (processGraph.compareAndSet(null, created)) created else checkNotNull(processGraph.load())
}

@OptIn(ExperimentalAtomicApi::class)
internal val appGraph: AppGraph
    get() = checkNotNull(processGraph.load()) { "initAppGraph() has not run" }

@OptIn(ExperimentalAtomicApi::class)
internal fun replaceAppGraphForTests(graph: AppGraph?) {
    processGraph.store(graph)
}

@OptIn(ExperimentalAtomicApi::class)
internal val appGraphOrNull: AppGraph?
    get() = processGraph.load()

@OptIn(ExperimentalAtomicApi::class)
private val processGraph = AtomicReference<AppGraph?>(null)
