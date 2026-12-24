package ee.nano.testsupport

import androidx.lifecycle.SavedStateHandle
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPollenForecastRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.usecase.LoadForecastMarkOverlaysUseCase
import ee.nano.domain.usecase.LoadMeasuredPollenUseCase
import ee.nano.domain.usecase.ObservePersonCoursesUseCase
import ee.nano.domain.usecase.UpdateMeasuredDateUseCase
import ee.nano.ui.forecast.PollenForecastViewModel
import ee.nano.ui.pollen.PollenViewModel
import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import ee.nano.util.IClock

internal fun pollenForecastViewModel(
    repository: IPollenForecastRepository,
    profileRepository: IUserProfileRepository,
    contextRepo: ISelectedContextRepository = selectedContextRepository(profileRepository),
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    medications: IMedicationRepository = FakeMedicationRepository(),
    sync: FakeSyncRoles = FakeSyncRoles(),
    savedState: SavedStateHandle = SavedStateHandle(),
    clock: IClock = DefaultClock(),
) = PollenForecastViewModel(
    repository = repository,
    profileRepository = profileRepository,
    contextRepo = contextRepo,
    symptomCatalog = symptomCatalog,
    linkedChildrenData = sync,
    dependentsData = sync,
    loadOverlays = LoadForecastMarkOverlaysUseCase(diaryEntries, symptomCatalog, dayMarks, medications, sync, sync, sync, clock),
    observePersonCourses = ObservePersonCoursesUseCase(medications, contextRepo, sync, sync, sync, clock),
    savedState = savedState,
    clock = clock,
)

internal fun pollenViewModel(
    repository: IPollenRepository,
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    medications: IMedicationRepository = FakeMedicationRepository(),
    profileStore: IUserProfileRepository,
    contextRepo: ISelectedContextRepository = selectedContextRepository(profileStore),
    sync: FakeSyncRoles = FakeSyncRoles(),
    clock: IClock = DefaultClock(),
    loadMeasured: LoadMeasuredPollenUseCase = LoadMeasuredPollenUseCase(repository) { DateUtils.today(clock) },
    savedState: SavedStateHandle = SavedStateHandle(),
) = PollenViewModel(
    loadMeasured = loadMeasured,
    diaryEntries = diaryEntries,
    symptomCatalog = symptomCatalog,
    dayMarks = dayMarks,
    medications = medications,
    profileStore = profileStore,
    contextRepo = contextRepo,
    updateMeasuredDate = UpdateMeasuredDateUseCase(contextRepo),
    observePersonCourses = ObservePersonCoursesUseCase(medications, contextRepo, sync, sync, sync, clock),
    ownRemoteData = sync,
    linkedChildrenData = sync,
    dependentsData = sync,
    savedState = savedState,
)
