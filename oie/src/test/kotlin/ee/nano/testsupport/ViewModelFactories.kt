package ee.nano.testsupport

import android.content.Context
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import ee.nano.sync.IFirebaseProvider
import ee.nano.sync.SyncService
import ee.nano.sync.SyncViewModel
import ee.nano.ui.analysis.AnalysisDataViewModel
import ee.nano.ui.analysis.CorrelationViewModel
import ee.nano.ui.analysis.EffectivenessTimelineViewModel
import ee.nano.ui.diary.CalendarViewModel
import ee.nano.ui.forecast.OieForecastViewModel
import ee.nano.ui.oie.OieViewModel
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineScope

internal fun correlationViewModel(
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    medications: IMedicationRepository = FakeMedicationRepository(),
    getMergedOieData: GetMergedOieDataUseCase,
) = CorrelationViewModel(
    diaryEntries = diaryEntries,
    symptomCatalog = symptomCatalog,
    dayMarks = dayMarks,
    medications = medications,
    getMergedOieData = getMergedOieData,
)

internal fun oieForecastViewModel(repository: IOieForecastRepository, profileRepository: IUserProfileRepository) =
    OieForecastViewModel(repository = repository, profileRepository = profileRepository)

internal fun effectivenessTimelineViewModel(
    getEffectivenessTimelineUseCase: GetEffectivenessTimelineUseCase,
    contextRepo: ISelectedContextRepository,
) = EffectivenessTimelineViewModel(getEffectivenessTimelineUseCase = getEffectivenessTimelineUseCase, contextRepo = contextRepo)

internal fun calendarViewModel(
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    medications: IMedicationRepository = FakeMedicationRepository(),
    oieRepo: IOieRepository,
    reminderScheduler: IMedicationReminderScheduler,
    pendingCleanups: IPendingCleanupRepository = FakePendingCleanupRepository(),
    todayProvider: () -> String = DateUtils::today,
    dayCheckIntervalMillis: Long = 60_000L,
    profileStore: IUserProfileRepository,
) = CalendarViewModel(
    diaryEntries = diaryEntries,
    symptomCatalog = symptomCatalog,
    dayMarks = dayMarks,
    medications = medications,
    oieRepo = oieRepo,
    reminderScheduler = reminderScheduler,
    pendingCleanups = pendingCleanups,
    todayProvider = todayProvider,
    dayCheckIntervalMillis = dayCheckIntervalMillis,
    profileStore = profileStore,
)

internal fun oieViewModel(
    repository: IOieRepository,
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    medications: IMedicationRepository = FakeMedicationRepository(),
    profileStore: IUserProfileRepository,
) = OieViewModel(
    repository = repository,
    diaryEntries = diaryEntries,
    symptomCatalog = symptomCatalog,
    dayMarks = dayMarks,
    medications = medications,
    profileStore = profileStore,
)

internal fun analysisDataViewModel(
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    medications: IMedicationRepository = FakeMedicationRepository(),
    pendingCleanups: IPendingCleanupRepository = FakePendingCleanupRepository(),
    profileStore: IUserProfileRepository,
    clock: IClock,
    getMergedOieData: GetMergedOieDataUseCase,
    exportCsvUseCase: ExportCsvUseCase = ExportCsvUseCase(),
) = AnalysisDataViewModel(
    diaryEntries = diaryEntries,
    symptomCatalog = symptomCatalog,
    dayMarks = dayMarks,
    medications = medications,
    pendingCleanups = pendingCleanups,
    profileStore = profileStore,
    clock = clock,
    getMergedOieData = getMergedOieData,
    exportCsvUseCase = exportCsvUseCase,
)

internal fun syncViewModel(
    profileStore: IUserProfileRepository,
    personCache: IPersonCacheRepository,
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    medications: IMedicationRepository = FakeMedicationRepository(),
    pendingCleanups: IPendingCleanupRepository = FakePendingCleanupRepository(),
    contextRepo: ISelectedContextRepository,
    syncService: SyncService,
) = SyncViewModel(
    profileStore = profileStore,
    personCache = personCache,
    diaryEntries = diaryEntries,
    symptomCatalog = symptomCatalog,
    dayMarks = dayMarks,
    medications = medications,
    pendingCleanups = pendingCleanups,
    contextRepo = contextRepo,
    syncService = syncService,
)

internal fun syncService(
    context: Context,
    scope: CoroutineScope,
    profileStore: UserProfileStore,
    medications: IMedicationRepository = FakeMedicationRepository(),
    localDataWipe: ILocalDataWipe = FakeLocalDataWipe(),
    reminders: IMedicationReminderScheduler = FakeMedicationReminderScheduler(),
    firebase: IFirebaseProvider = FakeFirebaseProvider(),
) = SyncService(
    context = context, scope = scope, profileStore = profileStore, medications = medications,
    localDataWipe = localDataWipe, reminders = reminders, firebase = firebase,
)
