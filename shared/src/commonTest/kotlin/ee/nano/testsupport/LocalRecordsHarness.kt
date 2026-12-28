package ee.nano.testsupport

import ee.nano.data.local.DiaryDao
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.repository.DayMarkRepositoryImpl
import ee.nano.data.repository.DiaryEntryRepositoryImpl
import ee.nano.data.repository.MedicationRepositoryImpl
import ee.nano.data.repository.SymptomCatalogRepositoryImpl
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.sync.RemoteCleanupFlush
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.usecase.DayWriteLocks
import ee.nano.domain.usecase.EditDayMarkUseCase
import ee.nano.domain.usecase.MarkMedicationTakenUseCase
import ee.nano.domain.usecase.SaveDiaryEntryUseCase
import ee.nano.domain.usecase.SaveMedicationCourseUseCase
import ee.nano.domain.usecase.ToggleDayMarkUseCase
import ee.nano.domain.usecase.UpdateMedicationEntryUseCase
import kotlinx.coroutines.Job

internal class LocalRecordsHarness(
    val sync: FakeSyncRoles = FakeSyncRoles(),
    val profile: FakeUserProfileRepository = FakeUserProfileRepository(),
    val clock: TestClock = TestClock("2026-06-15T08:00:00Z"),
    private val name: String = "pollen_diary_local_records.db"
) {
    private var db: DiaryDatabase? = null

    val dao: DiaryDao get() = requireNotNull(db).diaryDao()

    val dayMarks get() = DayMarkRepositoryImpl(dao)
    val diaryEntries get() = DiaryEntryRepositoryImpl(dao)
    val medications get() = MedicationRepositoryImpl(dao)
    val symptomCatalog get() = SymptomCatalogRepositoryImpl(dao)
    val reminders = FakeMedicationReminderScheduler()

    private val dayLocks = DayWriteLocks()

    val router: RemoteWriteRouter get() = RemoteWriteRouter(
        syncAuth = sync,
        diaryWrites = sync,
        medicationWrites = sync,
        profileStore = profile,
        personCache = FakePersonCacheRepository(profile),
        ownRemoteData = sync,
        linkedChildrenData = sync,
        dependentsData = sync,
        listenerSettlement = sync,
        remoteDeletes = UploadingRemoteDeletes,
        symptomCatalog = symptomCatalog,
        currentStationId = { profile.getSelectedStation().id },
        clock = clock,
    )

    val toggleDayMark get() = ToggleDayMarkUseCase(dayMarks, router, dayLocks, clock)
    val editDayMark get() = EditDayMarkUseCase(dayMarks, router, dayLocks, clock)
    val saveDiaryEntry get() =
        SaveDiaryEntryUseCase(diaryEntries, symptomCatalog, router, RemoteCleanupFlush { Job().apply { complete() } }, dayLocks, clock)
    val saveMedicationCourse get() = SaveMedicationCourseUseCase(medications, reminders, router, clock)
    val updateMedicationCourse get() = UpdateMedicationEntryUseCase(medications, reminders, router)
    val markTaken get() = MarkMedicationTakenUseCase(medications, router, clock)

    fun open() {
        testDatabasePath(name)
        reopen()
    }

    fun reopen() {
        db?.close()
        db = DiaryDatabase.buildDatabase(testDatabaseBuilder(name), testDriver())
    }

    fun close() {
        db?.close()
        db = null
    }

    fun signIn(uid: String) {
        sync.isAvailable.value = true
        sync.currentUid.value = uid
        profile.setFirebaseUid(uid)
    }

    fun linkChild(uid: String, nickname: String = "Laps") {
        sync.linkedChildren.value += LinkedChild(uid = uid, nickname = nickname, avatar = "🧒", colorIndex = 0)
        sync.linkedChildrenLoaded.value = true
    }

    fun addDependent(id: String, nickname: String = "Vanaema") {
        sync.dependents.value += DependentPerson(id = id, nickname = nickname, avatar = "👵", colorIndex = 0)
        sync.dependentsSettled.value = true
    }

    suspend fun markDay(date: String, targetUid: String? = null, note: String = "") =
        toggleDayMark(ToggleDayMarkUseCase.Change.Toggle, date, note, targetUid) { profile.getSelectedStation().id }

    suspend fun saveEntry(date: String, targetUid: String? = null, notes: String = "", existing: DiaryEntry? = null) =
        saveDiaryEntry(
            SaveDiaryEntryUseCase.EntryForm(
                dateStr = date,
                existingEntry = existing,
                timeSlot = TimeSlot.FULL_DAY,
                hour = null,
                overallSeverity = 5,
                notes = notes,
                symptoms = emptyMap(),
                allergens = emptyList(),
                stationId = profile.getSelectedStation().id,
                targetUid = targetUid
            ),
            emptyList()
        )

    suspend fun firstMedicationId(): Long = medications.getAllMedicationsOnce(null).first().id

    suspend fun saveCourse(startDate: String, targetUid: String? = null, endDate: String? = null): MedicationEntry {
        val requested = MedicationEntry(
            medicationId = firstMedicationId(),
            startDate = startDate,
            endDate = endDate,
            status = MedicationStatus.ACTIVE,
            targetUid = targetUid
        )
        check(saveMedicationCourse(requested, null, targetUid = { targetUid }, personName = { "" }).isEmpty())
        return courses(targetUid).single { it.startDate == startDate }
    }

    suspend fun editCourse(edited: MedicationEntry, targetUid: String? = edited.targetUid) {
        check(updateMedicationCourse(edited, targetUid, personName = { "" }).isEmpty())
    }

    suspend fun courses(targetUid: String?): List<MedicationEntry> =
        if (targetUid == null) medications.getAllMedicationEntriesOwn() else medications.getAllMedicationEntriesTarget(targetUid)
}

private object UploadingRemoteDeletes : RemoteDeleteQueue {
    override fun queueRemoteDelete(kind: String, remoteId: Long, targetUid: String?, sendTo: String?) = Unit

    override suspend fun deleteRowsAndQueue(kind: String, targetUid: String?, sendTo: () -> String?, deleteRows: suspend () -> List<Long>) {
        val _ = deleteRows()
    }

    override fun forgetRemoteDelete(kind: String, remoteId: Long, targetUid: String?, upload: () -> Unit) = upload()

    override suspend fun dropRemoteDelete(kind: String, remoteId: Long, targetUid: String?) = Unit

    override fun forgetRemoteDeleteUnlessKept(kind: String, remoteId: Long, targetUid: String?, keptBeside: List<Long>, upload: () -> Unit) = upload()

    override suspend fun queueStatusChange(courseId: Long, status: MedicationStatus, derivedFrom: Long, targetUid: String?) = Unit
}
