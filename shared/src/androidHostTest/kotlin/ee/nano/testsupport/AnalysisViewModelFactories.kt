package ee.nano.testsupport

import androidx.lifecycle.SavedStateHandle
import ee.nano.domain.repository.IAnalysisRunner
import ee.nano.domain.repository.ICsvFileWriter
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IPendingExportFileStore
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.usecase.BuildPersonExportBlockUseCase
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.usecase.GetMergedPollenDataUseCase
import ee.nano.domain.usecase.ObservePersonCoursesUseCase
import ee.nano.domain.usecase.PersonRecordsReader
import ee.nano.ui.analysis.AnalysisDataViewModel
import ee.nano.ui.analysis.CorrelationViewModel
import ee.nano.ui.analysis.EffectivenessTimelineViewModel
import ee.nano.util.DefaultClock
import ee.nano.util.IClock

internal fun correlationViewModel(
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    medications: IMedicationRepository = FakeMedicationRepository(),
    getMergedPollenData: GetMergedPollenDataUseCase,
    contextRepo: ISelectedContextRepository = selectedContextRepository(FakeUserProfileRepository()),
    sync: FakeSyncRoles = FakeSyncRoles(),
    analysisRunner: IAnalysisRunner = InPlaceAnalysisRunner,
    clock: IClock = DefaultClock(),
) = CorrelationViewModel(
    diaryEntries = diaryEntries,
    symptomCatalog = symptomCatalog,
    dayMarks = dayMarks,
    medications = medications,
    getMergedPollenData = getMergedPollenData,
    contextRepo = contextRepo,
    ownRemoteData = sync,
    linkedChildrenData = sync,
    dependentsData = sync,
    analysisRunner = analysisRunner,
    clock = clock,
)

internal fun effectivenessTimelineViewModel(
    getEffectivenessTimelineUseCase: GetEffectivenessTimelineUseCase,
    contextRepo: ISelectedContextRepository,
    analysisRunner: IAnalysisRunner = InPlaceAnalysisRunner,
) = EffectivenessTimelineViewModel(
    getEffectivenessTimelineUseCase = getEffectivenessTimelineUseCase,
    contextRepo = contextRepo,
    analysisRunner = analysisRunner,
)

internal object InPlaceAnalysisRunner : IAnalysisRunner {
    override suspend fun <T> compute(block: suspend () -> T): T = block()
}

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
    getMergedPollenData: GetMergedPollenDataUseCase,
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
    getMergedPollenData = getMergedPollenData,
    exportCsvUseCase = exportCsvUseCase,
    buildPersonExportBlock = BuildPersonExportBlockUseCase(
        PersonRecordsReader(diaryEntries, dayMarks, medications, pendingCleanups, sync, sync),
        symptomCatalog,
        profileStore,
        personCache,
        sync,
        sync,
        exportDayClock,
    ),
    contextRepo = contextRepo,
    observePersonCourses = ObservePersonCoursesUseCase(medications, contextRepo, sync, sync, sync, clock),
    pendingExports = pendingExports,
    csvFiles = csvFiles,
    ownRemoteData = sync,
    linkedChildrenData = sync,
    dependentsData = sync,
    syncAuth = sync,
    listenerSettlement = sync,
    savedState = savedState,
)
