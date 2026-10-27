package ee.nano.testsupport

import androidx.lifecycle.SavedStateHandle
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.ListenerSettlement
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RemoteCleanupFlush
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.usecase.ChangeQuickMarkUseCase
import ee.nano.domain.usecase.DayWriteLocks
import ee.nano.domain.usecase.DeleteDiaryEntryUseCase
import ee.nano.domain.usecase.DeleteMedicationCourseUseCase
import ee.nano.domain.usecase.DeleteMedicationRecordUseCase
import ee.nano.domain.usecase.DeleteTakenLogsInRangeUseCase
import ee.nano.domain.usecase.EditDayMarkUseCase
import ee.nano.domain.usecase.EditSymptomCatalogUseCase
import ee.nano.domain.usecase.MarkMedicationTakenUseCase
import ee.nano.domain.usecase.SaveDiaryEntryUseCase
import ee.nano.domain.usecase.SaveMedicationCourseUseCase
import ee.nano.domain.usecase.SaveMedicationRecordUseCase
import ee.nano.domain.usecase.ToggleDayMarkUseCase
import ee.nano.domain.usecase.UpdateMedicationEntryUseCase
import ee.nano.domain.repository.MedicationChangeSignal
import ee.nano.ui.diary.CalendarViewModel
import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import kotlinx.coroutines.Job

internal fun calendarViewModel(
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    medications: IMedicationRepository = FakeMedicationRepository(),
    pollenRepo: IPollenRepository,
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
    medicationChanges: MedicationChangeSignal = MedicationChangeSignal(),
) = CalendarViewModel(
    diaryEntries = diaryEntries,
    symptomCatalog = symptomCatalog,
    dayMarks = dayMarks,
    medications = medications,
    pollenRepo = pollenRepo,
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
    medicationChanges = medicationChanges,
)
