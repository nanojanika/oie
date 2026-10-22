package ee.nano.testsupport

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.ServerCopy
import ee.nano.domain.repository.IAnalysisRunner
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.ICsvFileWriter
import ee.nano.domain.repository.IPendingExportFileStore
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.ListenerSettlement
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RemoteCleanupFlush
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.RemoteStamps
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.sync.RelationCommands
import ee.nano.domain.sync.RelationsState
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.sync.SyncedCollection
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
import ee.nano.domain.usecase.PersonRecordsReader
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import ee.nano.domain.usecase.LoadForecastMarkOverlaysUseCase
import ee.nano.domain.usecase.LoadMeasuredOieUseCase
import ee.nano.domain.usecase.MarkMedicationTakenUseCase
import ee.nano.domain.usecase.DayWriteLocks
import ee.nano.domain.usecase.SaveDiaryEntryUseCase
import ee.nano.domain.usecase.SaveMedicationCourseUseCase
import ee.nano.domain.usecase.SaveMedicationRecordUseCase
import ee.nano.domain.usecase.ToggleDayMarkUseCase
import ee.nano.domain.usecase.UpdateMeasuredDateUseCase
import ee.nano.domain.usecase.UpdateMedicationEntryUseCase
import ee.nano.sync.PendingRemoteCleanupFlusher
import ee.nano.sync.IFirebaseProvider
import ee.nano.sync.RemoteWriteOrder
import ee.nano.sync.AccountDeletionGuard
import ee.nano.sync.SyncService
import ee.nano.sync.SyncViewModel
import ee.nano.ui.navigation.AppViewModel
import ee.nano.app.DatabaseGateViewModel
import ee.nano.domain.repository.IDiaryDatabaseOpener
import ee.nano.ui.analysis.AnalysisDataViewModel
import ee.nano.ui.analysis.CorrelationViewModel
import ee.nano.ui.analysis.EffectivenessTimelineViewModel
import ee.nano.ui.diary.CalendarViewModel
import ee.nano.ui.forecast.OieForecastViewModel
import ee.nano.ui.oie.OieViewModel
import ee.nano.ui.settings.ProfileEditorViewModel
import ee.nano.ui.settings.SettingsViewModel
import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.coroutines.ContinuationInterceptor

internal fun correlationViewModel(
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    medications: IMedicationRepository = FakeMedicationRepository(),
    getMergedOieData: GetMergedOieDataUseCase,
    contextRepo: ISelectedContextRepository = selectedContextRepository(FakeUserProfileRepository()),
    sync: FakeSyncRoles = FakeSyncRoles(),
    analysisRunner: IAnalysisRunner = InPlaceAnalysisRunner,
    clock: IClock = DefaultClock(),
) = CorrelationViewModel(
    diaryEntries = diaryEntries,
    symptomCatalog = symptomCatalog,
    dayMarks = dayMarks,
    medications = medications,
    getMergedOieData = getMergedOieData,
    contextRepo = contextRepo,
    ownRemoteData = sync,
    linkedChildrenData = sync,
    dependentsData = sync,
    analysisRunner = analysisRunner,
    clock = clock,
)

internal fun oieForecastViewModel(
    repository: IOieForecastRepository,
    profileRepository: IUserProfileRepository,
    contextRepo: ISelectedContextRepository = selectedContextRepository(profileRepository),
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    medications: IMedicationRepository = FakeMedicationRepository(),
    sync: FakeSyncRoles = FakeSyncRoles(),
    savedState: SavedStateHandle = SavedStateHandle(),
    clock: IClock = DefaultClock(),
) = OieForecastViewModel(
    repository = repository,
    profileRepository = profileRepository,
    contextRepo = contextRepo,
    symptomCatalog = symptomCatalog,
    linkedChildrenData = sync,
    dependentsData = sync,
    loadOverlays = LoadForecastMarkOverlaysUseCase(diaryEntries, symptomCatalog, dayMarks, medications, sync, sync, sync, clock),
    savedState = savedState,
    clock = clock,
)

internal fun <R> remoteWriteRouter(
    sync: R,
    profileStore: IUserProfileRepository,
    personCache: IPersonCacheRepository = FakePersonCacheRepository(profileStore),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    currentStationId: () -> Int = { profileStore.getSelectedStation().id },
    remoteDeletes: RemoteDeleteQueue = remoteCleanupFlusher(sync, profileStore, scope = virtualTimeAppScope()).remoteDeletes,
    clock: IClock = DefaultClock(),
) where R : SyncAuthState, R : OwnRemoteData, R : LinkedChildrenData, R : DependentsData,
        R : ListenerSettlement, R : DiaryRemoteWrites, R : MedicationRemoteWrites = RemoteWriteRouter(
    syncAuth = sync, diaryWrites = sync, medicationWrites = sync, profileStore = profileStore, personCache = personCache,
    ownRemoteData = sync, linkedChildrenData = sync, dependentsData = sync, listenerSettlement = sync, remoteDeletes = remoteDeletes,
    symptomCatalog = symptomCatalog, currentStationId = currentStationId, clock = clock,
)

internal fun virtualTimeAppScope(scheduler: TestCoroutineScheduler = TestCoroutineScheduler()): CoroutineScope =
    CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(scheduler))

internal fun <R> remoteCleanupFlusher(
    sync: R,
    profileStore: IUserProfileRepository,
    pendingCleanups: IPendingCleanupRepository = FakePendingCleanupRepository(),
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    clock: () -> Long = System::currentTimeMillis,
    writeOrder: RemoteWriteOrder = RemoteWriteOrder(),
): PendingRemoteCleanupFlusher where R : SyncAuthState, R : OwnRemoteData, R : LinkedChildrenData, R : DependentsData,
        R : DiaryRemoteWrites, R : MedicationRemoteWrites =
    PendingRemoteCleanupFlusher(
        scope, pendingCleanups, diaryEntries, symptomCatalog, dayMarks, sync, sync, sync, profileStore, sync, sync, sync,
        NoServerReads, closedRestoreCheck(), clock, writeOrder, AccountDeletionGuard(),
    )

private object NoServerReads : RemoteStamps {
    override suspend fun serverUpdatedAt(uid: String, collection: SyncedCollection, id: Long): Long? = error("no server read on a checked install")
    override suspend fun serverCopy(uid: String, collection: SyncedCollection, id: Long): ServerCopy? = error("no server read on a checked install")
}

internal fun appViewModel(
    profiles: IUserProfileRepository = FakeUserProfileRepository(),
    sync: FakeSyncRoles = FakeSyncRoles(),
    clock: IClock = DefaultClock(),
) = AppViewModel(profiles = profiles, relationsState = sync, relationCommands = sync, accountCommands = sync, clock = clock)

internal fun profileEditorViewModel(
    profiles: IUserProfileRepository = FakeUserProfileRepository(),
    contextRepo: ISelectedContextRepository = selectedContextRepository(profiles),
    sync: FakeSyncRoles = FakeSyncRoles(),
) = ProfileEditorViewModel(
    profiles = profiles,
    contextRepo = contextRepo,
    syncAuth = sync,
    ownRemoteData = sync,
    linkedParentsData = sync,
    listenerSettlement = sync,
    relationsState = sync,
    relationCommands = sync,
    accountCommands = sync,
)

internal fun <R> settingsViewModel(
    profiles: IUserProfileRepository = FakeUserProfileRepository(),
    contextRepo: ISelectedContextRepository = selectedContextRepository(profiles),
    sync: R,
) where R : SyncAuthState, R : LinkedChildrenData, R : LinkedParentsData, R : DependentsData, R : RelationsState,
        R : RelationCommands, R : AccountCommands = SettingsViewModel(
    profiles = profiles,
    contextRepo = contextRepo,
    syncAuth = sync,
    linkedChildrenData = sync,
    linkedParentsData = sync,
    dependentsData = sync,
    relationsState = sync,
    relationCommands = sync,
    accountCommands = sync,
)

internal fun effectivenessTimelineViewModel(
    getEffectivenessTimelineUseCase: GetEffectivenessTimelineUseCase,
    contextRepo: ISelectedContextRepository,
    analysisRunner: IAnalysisRunner = InPlaceAnalysisRunner,
) = EffectivenessTimelineViewModel(
    getEffectivenessTimelineUseCase = getEffectivenessTimelineUseCase, contextRepo = contextRepo, analysisRunner = analysisRunner,
)

internal object InPlaceAnalysisRunner : IAnalysisRunner {
    override suspend fun <T> compute(block: suspend () -> T): T = block()
}

internal fun calendarViewModel(
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    medications: IMedicationRepository = FakeMedicationRepository(),
    oieRepo: IOieRepository,
    reminderScheduler: IMedicationReminderScheduler,
    pendingCleanups: IPendingCleanupRepository = FakePendingCleanupRepository(),
    dayCheckIntervalMillis: Long = CalendarViewModel.DAY_CHECK_INTERVAL_MILLIS,
    profileStore: IUserProfileRepository,
    sync: FakeSyncRoles = FakeSyncRoles().apply { currentUid.value = "me" },
    remoteWrites: RemoteWriteRouter = remoteWriteRouter(sync, FakeUserProfileRepository(), symptomCatalog = symptomCatalog),
    cleanupFlush: RemoteCleanupFlush = RemoteCleanupFlush { Job().apply { complete() } },
    contextRepo: ISelectedContextRepository = selectedContextRepository(profileStore),
    savedState: SavedStateHandle = SavedStateHandle(),
    dayLocks: DayWriteLocks = DayWriteLocks(),
    writeClock: IClock = DefaultClock(),
    todayProvider: () -> String = { DateUtils.today(writeClock) },
) = CalendarViewModel(
    diaryEntries = diaryEntries,
    symptomCatalog = symptomCatalog,
    dayMarks = dayMarks,
    medications = medications,
    oieRepo = oieRepo,
    reminderScheduler = reminderScheduler,
    saveDiaryEntry = SaveDiaryEntryUseCase(diaryEntries, symptomCatalog, remoteWrites, cleanupFlush, dayLocks, writeClock),
    toggleDayMark = ToggleDayMarkUseCase(dayMarks, remoteWrites, dayLocks, writeClock),
    saveMedicationCourse = SaveMedicationCourseUseCase(medications, reminderScheduler, remoteWrites, writeClock),
    markTaken = MarkMedicationTakenUseCase(medications, remoteWrites, writeClock),
    updateMedicationEntry = UpdateMedicationEntryUseCase(medications, reminderScheduler, remoteWrites),
    deleteMedicationCourse = DeleteMedicationCourseUseCase(medications, reminderScheduler, remoteWrites),
    saveMedicationRecord = SaveMedicationRecordUseCase(medications, remoteWrites, writeClock),
    deleteMedicationRecord = DeleteMedicationRecordUseCase(medications, reminderScheduler, remoteWrites),
    deleteTakenLogsInRange = DeleteTakenLogsInRangeUseCase(
        medications, remoteWrites, writeClock, UpdateMedicationEntryUseCase(medications, reminderScheduler, remoteWrites)
    ),
    editDayMark = EditDayMarkUseCase(dayMarks, remoteWrites, dayLocks, writeClock),
    changeQuickMark = ChangeQuickMarkUseCase(dayMarks, remoteWrites, writeClock),
    deleteDiaryEntry = DeleteDiaryEntryUseCase(diaryEntries, remoteWrites),
    editSymptomCatalog = EditSymptomCatalogUseCase(symptomCatalog),
    remoteWrites = remoteWrites,
    todayProvider = todayProvider,
    dayCheckIntervalMillis = dayCheckIntervalMillis,
    profileStore = profileStore,
    contextRepo = contextRepo,
    syncAuth = sync,
    ownRemoteData = sync,
    linkedChildrenData = sync,
    dependentsData = sync,
    listenerSettlement = sync,
    diaryWrites = sync,
    clock = writeClock,
    savedState = savedState,
)

internal fun oieViewModel(
    repository: IOieRepository,
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    medications: IMedicationRepository = FakeMedicationRepository(),
    profileStore: IUserProfileRepository,
    contextRepo: ISelectedContextRepository = selectedContextRepository(profileStore),
    sync: FakeSyncRoles = FakeSyncRoles(),
    clock: IClock = DefaultClock(),
    loadMeasured: LoadMeasuredOieUseCase = LoadMeasuredOieUseCase(repository) { DateUtils.today(clock) },
    savedState: SavedStateHandle = SavedStateHandle(),
) = OieViewModel(
    loadMeasured = loadMeasured,
    diaryEntries = diaryEntries,
    symptomCatalog = symptomCatalog,
    dayMarks = dayMarks,
    medications = medications,
    profileStore = profileStore,
    contextRepo = contextRepo,
    updateMeasuredDate = UpdateMeasuredDateUseCase(contextRepo),
    ownRemoteData = sync,
    linkedChildrenData = sync,
    dependentsData = sync,
    savedState = savedState,
)

internal fun analysisDataViewModel(
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    medications: IMedicationRepository = FakeMedicationRepository(),
    pendingCleanups: IPendingCleanupRepository = FakePendingCleanupRepository(),
    profileStore: IUserProfileRepository,
    personCache: IPersonCacheRepository = FakePersonCacheRepository(),
    sync: FakeSyncRoles = FakeSyncRoles(),
    clock: IClock,
    getMergedOieData: GetMergedOieDataUseCase,
    exportCsvUseCase: ExportCsvUseCase = ExportCsvUseCase(),
    contextRepo: ISelectedContextRepository = selectedContextRepository(profileStore),
    pendingExports: IPendingExportFileStore = FakePendingExportFileStore(),
    csvFiles: ICsvFileWriter = FakeCsvFileWriter(),
    savedState: SavedStateHandle = SavedStateHandle(),
    exportDayClock: IClock = TestClock("2026-06-03T09:00:00Z"),
) = AnalysisDataViewModel(
    diaryEntries = diaryEntries,
    symptomCatalog = symptomCatalog,
    dayMarks = dayMarks,
    medications = medications,
    profileStore = profileStore,
    clock = clock,
    getMergedOieData = getMergedOieData,
    exportCsvUseCase = exportCsvUseCase,
    buildPersonExportBlock = BuildPersonExportBlockUseCase(
        PersonRecordsReader(diaryEntries, dayMarks, medications, pendingCleanups, sync, sync),
        symptomCatalog, profileStore, personCache, sync, sync, exportDayClock,
    ),
    contextRepo = contextRepo,
    pendingExports = pendingExports,
    csvFiles = csvFiles,
    ownRemoteData = sync,
    linkedChildrenData = sync,
    dependentsData = sync,
    syncAuth = sync,
    listenerSettlement = sync,
    savedState = savedState,
)

internal fun <R> syncViewModel(
    profileStore: IUserProfileRepository,
    personCache: IPersonCacheRepository,
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    pendingCleanups: IPendingCleanupRepository = FakePendingCleanupRepository(),
    contextRepo: ISelectedContextRepository,
    sync: R,
    oieRepository: IOieRepository = FakeOieRepository(emptyList()),
    clock: IClock = DefaultClock(),
    savedState: SavedStateHandle = SavedStateHandle(),
) where R : SyncAuthState, R : OwnRemoteData, R : LinkedChildrenData, R : DependentsData, R : LinkedParentsData,
        R : ListenerSettlement, R : DiaryRemoteWrites, R : MedicationRemoteWrites = remoteCleanupFlusher(
    sync, profileStore, pendingCleanups, diaryEntries, symptomCatalog, dayMarks
).also { it.start() }.let { flusher -> SyncViewModel(
    profileStore = profileStore,
    personCache = personCache,
    symptomCatalog = symptomCatalog,
    contextRepo = contextRepo,
    syncAuth = sync,
    ownRemoteData = sync,
    linkedChildrenData = sync,
    dependentsData = sync,
    linkedParentsData = sync,
    listenerSettlement = sync,
    diaryWrites = sync,
    writes = remoteWriteRouter(sync, profileStore, personCache, symptomCatalog, { contextRepo.selectedContext.value.station.id }, flusher.remoteDeletes),
    updateMeasuredDate = UpdateMeasuredDateUseCase(contextRepo),
    loadMeasured = LoadMeasuredOieUseCase(oieRepository) { DateUtils.today(clock) },
    clock = clock,
    savedState = savedState,
) }

internal fun syncService(
    context: Context,
    scope: CoroutineScope,
    profileStore: UserProfileStore,
    medications: IMedicationRepository = FakeMedicationRepository(),
    localDataWipe: ILocalDataWipe = FakeLocalDataWipe(),
    reminders: IMedicationReminderScheduler = FakeMedicationReminderScheduler(),
    firebase: IFirebaseProvider = FakeFirebaseProvider(),
    pendingCleanups: IPendingCleanupRepository = FakePendingCleanupRepository(),
    ioDispatcher: CoroutineDispatcher = scope.coroutineContext[ContinuationInterceptor] as? CoroutineDispatcher ?: Dispatchers.Unconfined,
    writeOrder: RemoteWriteOrder = RemoteWriteOrder(),
    clock: IClock = DefaultClock(),
    accountDeletionGuard: AccountDeletionGuard = AccountDeletionGuard(),
    outbox: IOutboxRepository = FakeOutboxRepository(),
) = SyncService(
    context = context, scope = scope, profileStore = profileStore, medications = medications,
    localDataWipe = localDataWipe, reminders = reminders, firebase = firebase, pendingCleanups = pendingCleanups,
    ioDispatcher = ioDispatcher, clock = clock, writeOrder = writeOrder, accountDeletionGuard = accountDeletionGuard,
    outbox = outbox,
)

internal fun databaseGateViewModel(opener: IDiaryDatabaseOpener) = DatabaseGateViewModel(opener = opener)
