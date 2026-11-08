package ee.nano.data.repository.contract

import ee.nano.data.repository.LocalDataWipeImpl
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.OwnAdoption
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.LocalRow
import ee.nano.testsupport.LocalTable
import ee.nano.testsupport.LocalTable.*
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.medicationTakenFactId
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import ee.nano.domain.model.OwnCourseIdentity
import ee.nano.domain.model.OwnEntryIdentity
import ee.nano.domain.model.OwnMarkIdentity
import ee.nano.domain.model.OwnQuickMarkIdentity
import ee.nano.domain.model.OwnTakenIdentity
import ee.nano.domain.model.SweptOwnRecord
import ee.nano.domain.enum.TimeSlot
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.assertEquals

class LocalDataWipeImplContractTest : LocalDataWipeContract() {

    private val database = InMemoryDiaryDatabase()

    @BeforeTest
    fun openDatabase() = database.open()

    @AfterTest
    fun closeDatabase() = database.close()

    override fun createRepository() = LocalDataWipeImpl(database.dao)

    override suspend fun seedPerson(targetUid: String?) {
        val dao = database.dao
        dao.insertEntry(DiaryEntry(date = DATE, targetUid = targetUid))
        dao.insertQuickMark(QuickMark(date = DATE, icon = "🤧", targetUid = targetUid))
        dao.insertSymptomMark(SymptomMark(date = DATE, targetUid = targetUid))
        val recordId = dao.insertMedication(MedicationRecord(name = "Rohi $targetUid", isCustom = true, targetUid = targetUid))
        val courseId = dao.insertMedicationEntry(MedicationEntry(medicationId = recordId, startDate = DATE, targetUid = targetUid))
        dao.insertMedicationTakenLog(MedicationTakenLog(medicationEntryId = courseId, date = DATE))
        dao.insertPendingRemoteCleanup(
            PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 2, survivorId = 1, targetUid = targetUid),
        )
    }

    override suspend fun seedCatalog() {
        val dao = database.dao
        dao.insertMedication(MedicationRecord(name = "Tsetirisiin"))
        dao.insertSymptom(SymptomRecord(nameEt = "Aevastamine", icon = "🤧"))
        dao.insertSymptom(SymptomRecord(nameEt = "Oma", icon = "✨", isCustom = true))
        dao.insertCustomIcon(CustomIcon(icon = "🌼"))
    }

    override suspend fun rows(): List<LocalRow> {
        assertEquals(emptyList<String?>(), database.firstColumn("PRAGMA foreign_key_check"), "tables with orphaned rows")
        return QUERIES.flatMap { (table, sql) -> database.firstColumn(sql).map { LocalRow(table, it) } }
    }

    override suspend fun seedRecord(name: String, targetUid: String?): Long =
        database.dao.insertMedication(MedicationRecord(name = name, isCustom = true, targetUid = targetUid))

    override suspend fun seedCourse(course: MedicationEntry, logs: List<MedicationTakenLog>) {
        database.dao.insertMedicationEntry(course)
        logs.forEach { database.dao.insertMedicationTakenLog(it) }
    }

    override suspend fun seedStatusChange(courseId: Long, targetUid: String?) {
        database.dao.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_MEDICATION_STATUS_ACTIVE, loserId = courseId, survivorId = 0, targetUid = targetUid))
    }

    override suspend fun courseIds(): List<Long> = database.firstColumn("SELECT id FROM medication_entries").map { it!!.toLong() }

    override suspend fun takenLogIds(): List<Long> = database.firstColumn("SELECT id FROM medication_taken_log").map { it!!.toLong() }

    override suspend fun statusChanges(): List<String> =
        database.firstColumn("SELECT loser_id || ':' || IFNULL(target_uid, '') FROM pending_remote_cleanups").map { it.orEmpty() }

    @Test
    fun `hasUnsentForTarget sees a person's PENDING row in any table or a queued cleanup - never a SYNCED row`() = runTest {
        val dao = database.dao
        val repo = createRepository()
        dao.insertEntry(DiaryEntry(date = DATE, targetUid = "synced", syncState = SyncState.SYNCED))
        dao.insertQuickMark(QuickMark(date = DATE, icon = "🤧", targetUid = "synced", syncState = SyncState.SYNCED))
        val record = dao.insertMedication(MedicationRecord(name = "Rohi", isCustom = true, targetUid = "synced", syncState = SyncState.SYNCED))
        val course = dao.insertMedicationEntry(MedicationEntry(medicationId = record, startDate = DATE, targetUid = "synced", syncState = SyncState.SYNCED))
        kotlin.test.assertFalse(repo.hasUnsentForTarget("synced"))
        kotlin.test.assertFalse(repo.hasUnsentForTarget("nobody"))

        dao.insertMedicationTakenLog(MedicationTakenLog(medicationEntryId = course, date = DATE, syncState = SyncState.PENDING))
        kotlin.test.assertTrue(repo.hasUnsentForTarget("synced"), "a taken log counts for its course's person")

        dao.insertSymptomMark(SymptomMark(date = DATE, targetUid = "mark", syncState = SyncState.PENDING))
        kotlin.test.assertTrue(repo.hasUnsentForTarget("mark"))
        dao.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 2, survivorId = 1, targetUid = "cleanup"))
        kotlin.test.assertTrue(repo.hasUnsentForTarget("cleanup"))
    }

    @Test
    fun `the sweep deletes only the owner's SYNCED rows that are the documents' records - never another phone's record under the same id`() = runTest {
        val dao = database.dao
        dao.insertQuickMark(QuickMark(id = 3, date = DATE, icon = "🤧", createdAt = 100, syncState = SyncState.SYNCED))
        dao.insertSymptomMark(SymptomMark(id = 3, date = DATE, createdAt = 100, syncState = SyncState.SYNCED))
        dao.insertSymptomMark(SymptomMark(id = 12, date = "2026-09-02", createdAt = 100, syncState = SyncState.PENDING))
        dao.insertEntry(DiaryEntry(id = 3, date = DATE, createdAt = 100, syncState = SyncState.SYNCED))
        dao.insertSymptom(SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧"))
        dao.insertDiarySymptom(DiarySymptom(3, 1, 3))
        val recordId = dao.insertMedication(MedicationRecord(name = "Rohi", isCustom = true))
        dao.insertMedicationEntry(MedicationEntry(id = 7, medicationId = recordId, startDate = DATE, createdAt = 100, syncState = SyncState.SYNCED))
        dao.insertMedicationTakenLog(MedicationTakenLog(id = 51, medicationEntryId = 7, date = DATE, syncState = SyncState.SYNCED))
        fun course(createdAt: Long) = OwnCourseIdentity(7, createdAt, "2026-08-01", "Muu")

        val others = listOf(
            OwnQuickMarkIdentity(3, DATE, "🌧", TimeSlot.FULL_DAY, null), OwnMarkIdentity(3, DATE, 200), OwnEntryIdentity(3, DATE, 200),
            course(200), OwnTakenIdentity(medicationTakenFactId(7, DATE), course(200), DATE),
        )
        assertEquals(emptyList<SweptOwnRecord>(), repository.deleteSyncedOwnRecords(others))
        assertEquals(listOf("3", "12"), database.firstColumn("SELECT id FROM symptom_marks ORDER BY id"))
        assertEquals(listOf("51"), database.firstColumn("SELECT id FROM medication_taken_log"))

        val mine = listOf(
            OwnQuickMarkIdentity(3, DATE, "🤧", TimeSlot.FULL_DAY, null), OwnMarkIdentity(3, DATE, 100), OwnMarkIdentity(12, "2026-09-02", 100),
            OwnEntryIdentity(3, DATE, 100), OwnTakenIdentity(medicationTakenFactId(7, DATE), course(100), DATE),
        )
        val swept = repository.deleteSyncedOwnRecords(mine)
        assertEquals(4, swept.size)
        assertEquals(emptyList<String?>(), database.firstColumn("SELECT id FROM quick_marks"))
        assertEquals(listOf("12"), database.firstColumn("SELECT id FROM symptom_marks"))
        assertEquals(emptyList<String?>(), database.firstColumn("SELECT diary_entry_id FROM diary_symptoms"))
        assertEquals(emptyList<String?>(), database.firstColumn("SELECT id FROM medication_taken_log"))
        assertEquals(listOf(7L), repository.deleteSyncedOwnRecords(listOf(course(100))).mapNotNull { it.course?.id })

        swept.forEach { repository.restoreSweptOwnRecord(it) }
        assertEquals(listOf("3", "12"), database.firstColumn("SELECT id FROM symptom_marks ORDER BY id"))
        assertEquals(listOf("3"), database.firstColumn("SELECT id FROM quick_marks"))
        assertEquals(listOf("3"), database.firstColumn("SELECT diary_entry_id FROM diary_symptoms"))
        assertEquals(emptyList<String?>(), database.firstColumn("PRAGMA foreign_key_check"))
    }

    @Test
    fun `an adopted own course goes by its remote id with its doses - never this phone's course or one with an unsent dose - and comes back with them`() = runTest {
        val dao = database.dao
        val recordId = dao.insertMedication(MedicationRecord(name = "Aerius", isCustom = true))
        dao.insertMedicationEntry(MedicationEntry(id = 9, medicationId = recordId, startDate = DATE, createdAt = 100, syncState = SyncState.SYNCED))
        dao.insertMedicationEntry(MedicationEntry(id = 21, medicationId = recordId, startDate = DATE, createdAt = 100, remoteId = 30, syncState = SyncState.SYNCED))
        dao.insertMedicationTakenLog(MedicationTakenLog(id = 61, medicationEntryId = 21, date = DATE, syncState = SyncState.SYNCED))
        dao.insertMedicationEntry(MedicationEntry(id = 22, medicationId = recordId, startDate = DATE, createdAt = 100, remoteId = 31, syncState = SyncState.SYNCED))
        dao.insertMedicationTakenLog(MedicationTakenLog(id = 62, medicationEntryId = 22, date = DATE, syncState = SyncState.PENDING))

        assertEquals(null, repository.deleteSyncedAdoptedOwnCourse(OwnCourseIdentity(9, 100, DATE, null)), "made here: no remote id")
        assertEquals(null, repository.deleteSyncedAdoptedOwnCourse(OwnCourseIdentity(31, 100, DATE, null)), "an unsent dose")
        assertEquals(emptyList<SweptOwnRecord>(), repository.deleteSyncedOwnRecords(listOf(OwnCourseIdentity(31, 100, DATE, null))), "an unsent dose, seen and missed too")
        assertEquals(null, repository.deleteSyncedAdoptedOwnCourse(OwnCourseIdentity(30, 200, "2026-08-01", null)), "another course under the id")
        val swept = requireNotNull(repository.deleteSyncedAdoptedOwnCourse(OwnCourseIdentity(30, 100, DATE, null)))
        assertEquals(listOf("9", "22"), database.firstColumn("SELECT id FROM medication_entries ORDER BY id"))
        assertEquals(listOf("62"), database.firstColumn("SELECT id FROM medication_taken_log"))
        assertEquals("Aerius", (swept.identity as OwnCourseIdentity).medicationName, "the medication's name kept for the restore")

        dao.insertMedicationEntry(MedicationEntry(id = 30, medicationId = recordId, startDate = "2026-08-01", createdAt = 300, syncState = SyncState.SYNCED))
        assertEquals(true, repository.restoreSweptOwnRecord(swept))
        assertEquals(listOf("21:30:SYNCED"), database.firstColumn("SELECT id || ':' || remote_id || ':' || sync_state FROM medication_entries WHERE id = 21"))
        assertEquals(listOf("61", "62"), database.firstColumn("SELECT id FROM medication_taken_log ORDER BY id"))
        assertEquals(emptyList<String?>(), database.firstColumn("SELECT id FROM pending_remote_cleanups"), "nothing queued for the server")

        val again = requireNotNull(repository.deleteSyncedAdoptedOwnCourse(OwnCourseIdentity(30, 100, DATE, null)))
        dao.insertMedicationEntry(MedicationEntry(id = 40, medicationId = recordId, startDate = DATE, createdAt = 100, remoteId = 30, syncState = SyncState.SYNCED))
        assertEquals(true, repository.restoreSweptOwnRecord(again))
        assertEquals(listOf("40"), database.firstColumn("SELECT medication_entry_id FROM medication_taken_log WHERE id = 61"))
        assertEquals(listOf("9", "22", "30", "40"), database.firstColumn("SELECT id FROM medication_entries ORDER BY id"))

        dao.deleteMedicationEntryById(40)
        dao.insertMedicationEntry(MedicationEntry(id = 41, medicationId = recordId, startDate = "2026-08-01", createdAt = 300, remoteId = 30, syncState = SyncState.SYNCED))
        assertEquals(false, repository.restoreSweptOwnRecord(again))
        dao.deleteMedicationEntryById(41)
        dao.insertMedicationEntry(MedicationEntry(id = 21, medicationId = recordId, startDate = "2026-08-01", createdAt = 300, syncState = SyncState.SYNCED))
        assertEquals(false, repository.restoreSweptOwnRecord(again))
        assertEquals(emptyList<String?>(), database.firstColumn("PRAGMA foreign_key_check"))
    }

    @Test
    fun `a record the parent wrote is kept as SYNCED - its later edit too - never over an unsent edit or this phone's own day - 6_10`() = runTest {
        val dao = database.dao
        val parents = SymptomMark(id = 31, date = "2026-10-17", notes = "ema", createdAt = 300, updatedAt = 310)
        assertEquals(OwnAdoption.WROTE, repository.adoptOwnSymptomMark(parents))
        assertEquals(OwnAdoption.HELD, repository.adoptOwnSymptomMark(parents), "the same stamp again")
        assertEquals(OwnAdoption.WROTE, repository.adoptOwnSymptomMark(parents.copy(notes = "ema 2", updatedAt = 320)))
        assertEquals(listOf("31:ema 2:SYNCED:320"), database.firstColumn("SELECT id || ':' || notes || ':' || sync_state || ':' || updated_at FROM symptom_marks"))
        assertEquals(emptyList<String?>(), database.firstColumn("SELECT id FROM pending_remote_cleanups"), "nothing queued for the server")

        dao.insertSymptomMark(SymptomMark(id = 32, date = "2026-10-18", createdAt = 100, updatedAt = 900, syncState = SyncState.PENDING))
        assertEquals(OwnAdoption.HELD, repository.adoptOwnSymptomMark(SymptomMark(id = 32, date = "2026-10-18", createdAt = 100, updatedAt = 950)))
        assertEquals(OwnAdoption.SKIPPED, repository.adoptOwnSymptomMark(SymptomMark(id = 32, date = "2026-10-18", createdAt = 200, updatedAt = 950)))
        assertEquals(OwnAdoption.SKIPPED, repository.adoptOwnSymptomMark(SymptomMark(id = 33, date = "2026-10-18", createdAt = 300)))
        assertEquals(listOf("31", "32"), database.firstColumn("SELECT id FROM symptom_marks ORDER BY id"))

        dao.insertQuickMark(QuickMark(id = 41, date = "2026-10-17", icon = "🤧", createdAt = 100, syncState = SyncState.SYNCED))
        assertEquals(OwnAdoption.WROTE, repository.adoptOwnQuickMark(QuickMark(id = 42, date = "2026-10-17", icon = "🌧", createdAt = 400, updatedAt = 410)))
        assertEquals(OwnAdoption.SKIPPED, repository.adoptOwnQuickMark(QuickMark(id = 41, date = "2026-10-17", icon = "🌧", createdAt = 999)))
        assertEquals(listOf("41:🤧", "42:🌧"), database.firstColumn("SELECT id || ':' || icon FROM quick_marks ORDER BY id"))

        dao.insertSymptom(SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧"))
        val sneezing = SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧")
        val entry = DiaryEntryWithDetails(
            entry = DiaryEntry(id = 51, date = "2026-10-17", createdAt = 500, updatedAt = 510),
            symptoms = listOf(DiarySymptom(51, 1, 2)),
            allergens = listOf(AllergenEntry(id = 77, diaryEntryId = 51, name = "Kass", category = AllergenCategory.ANIMAL)),
            symptomRecords = listOf(sneezing)
        )
        assertEquals(OwnAdoption.WROTE, repository.adoptOwnDiaryEntry(entry))
        assertEquals(listOf("51:1:2"), database.firstColumn("SELECT diary_entry_id || ':' || symptom_id || ':' || severity FROM diary_symptoms"))
        assertEquals(listOf("51:Kass"), database.firstColumn("SELECT diary_entry_id || ':' || name FROM allergen_entries"))
        val edited = entry.copy(entry = entry.entry.copy(updatedAt = 520), symptoms = listOf(DiarySymptom(51, 1, 3)), allergens = emptyList())
        assertEquals(OwnAdoption.WROTE, repository.adoptOwnDiaryEntry(edited))
        assertEquals(listOf("51:1:3"), database.firstColumn("SELECT diary_entry_id || ':' || symptom_id || ':' || severity FROM diary_symptoms"))
        assertEquals(emptyList<String?>(), database.firstColumn("SELECT name FROM allergen_entries"))
        dao.insertEntry(DiaryEntry(id = 60, date = "2026-10-18", createdAt = 100))
        assertEquals(OwnAdoption.SKIPPED, repository.adoptOwnDiaryEntry(entry.copy(entry = DiaryEntry(id = 61, date = "2026-10-18", createdAt = 600))))
        assertEquals(listOf("51:SYNCED", "60:SYNCED"), database.firstColumn("SELECT id || ':' || sync_state FROM diary_entries ORDER BY id"))
        assertEquals(emptyList<String?>(), database.firstColumn("PRAGMA foreign_key_check"))
    }

    @Test
    fun `a course the parent wrote is kept with its record and its dose goes onto that row - once a day - 6_11`() = runTest {
        val record = MedicationRecord(id = 700, name = "Lapse siirup", isCustom = true)
        val course = MedicationEntry(id = 9, medicationId = 700, startDate = DATE, createdAt = 900, updatedAt = 910)
        assertEquals(OwnAdoption.SKIPPED, repository.adoptOwnCourse(course, null), "its medication unknown here")
        assertEquals(OwnAdoption.WROTE, repository.adoptOwnCourse(course, record))
        assertEquals(OwnAdoption.HELD, repository.adoptOwnCourse(course, record))
        val row = database.firstColumn("SELECT id || ':' || remote_id || ':' || sync_state || ':' || reminder_enabled FROM medication_entries").single()
        val rowId = row!!.substringBefore(':')
        assertEquals("$rowId:9:SYNCED:0", row)
        assertEquals(listOf("Lapse siirup"), database.firstColumn("SELECT name FROM medication_records WHERE is_custom = 1"))

        val identity = OwnTakenIdentity(medicationTakenFactId(9, DATE), OwnCourseIdentity(9, 900, DATE, "Lapse siirup"), DATE)
        val dose = MedicationTakenLog(id = identity.docId, medicationEntryId = 9, date = DATE, takenByUid = "ema", updatedAt = 920)
        assertEquals(OwnAdoption.SKIPPED, repository.adoptOwnTakenLog(dose, identity.copy(course = OwnCourseIdentity(9, 1, "2026-01-01", null))), "another course")
        assertEquals(OwnAdoption.WROTE, repository.adoptOwnTakenLog(dose, identity))
        assertEquals(OwnAdoption.HELD, repository.adoptOwnTakenLog(dose, identity))
        assertEquals(listOf("$rowId:ema:SYNCED"), database.firstColumn("SELECT medication_entry_id || ':' || taken_by_uid || ':' || sync_state FROM medication_taken_log"))
        assertEquals(emptyList<String?>(), database.firstColumn("SELECT id FROM pending_remote_cleanups"), "nothing queued for the server")
        assertEquals(emptyList<String?>(), database.firstColumn("PRAGMA foreign_key_check"))
    }

    @Test
    fun `an unlinked child's PENDING rows - symptoms and allergens go unsent - and a record self still uses is handed over as PENDING`() = runTest {
        val dao = database.dao
        val symptomId = dao.insertSymptom(SymptomRecord(nameEt = "Aevastamine", icon = "🤧"))
        val entryId = dao.insertEntry(DiaryEntry(date = DATE, targetUid = CHILD, syncState = SyncState.PENDING))
        dao.insertDiarySymptom(DiarySymptom(entryId, symptomId, 3))
        dao.insertAllergen(AllergenEntry(diaryEntryId = entryId, name = "Kass", category = AllergenCategory.ANIMAL))
        dao.insertQuickMark(QuickMark(date = DATE, icon = "🤧", targetUid = CHILD, syncState = SyncState.PENDING))
        dao.insertSymptomMark(SymptomMark(date = DATE, targetUid = CHILD, syncState = SyncState.PENDING))
        val shared = dao.insertMedication(MedicationRecord(name = "Lapse rohi", isCustom = true, targetUid = CHILD, syncState = SyncState.PENDING))
        dao.insertMedicationEntry(MedicationEntry(medicationId = shared, startDate = DATE, targetUid = CHILD, syncState = SyncState.PENDING))
        dao.insertMedicationEntry(MedicationEntry(medicationId = shared, startDate = DATE))
        dao.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(PendingRemoteCleanup.KIND_DELETE_QUICK_MARK, 5, CHILD, 1L))

        repository.deleteUnlinkedChildData(CHILD)

        assertEquals(emptyList<String?>(), database.firstColumn("SELECT target_uid FROM diary_entries"))
        assertEquals(emptyList<String?>(), database.firstColumn("SELECT diary_entry_id FROM diary_symptoms"))
        assertEquals(emptyList<String?>(), database.firstColumn("SELECT diary_entry_id FROM allergen_entries"))
        assertEquals(emptyList<String?>(), database.firstColumn("SELECT id FROM quick_marks"))
        assertEquals(emptyList<String?>(), database.firstColumn("SELECT id FROM symptom_marks"))
        assertEquals(emptyList<String?>(), database.firstColumn("SELECT id FROM pending_remote_cleanups"))
        assertEquals(listOf(null), database.firstColumn("SELECT target_uid FROM medication_entries"))
        assertEquals(listOf(null), database.firstColumn("SELECT target_uid FROM medication_records WHERE id = $shared"))
        assertEquals(listOf("PENDING"), database.firstColumn("SELECT sync_state FROM medication_records WHERE id = $shared"), "handed over, it goes to self's namespace")
        assertEquals(emptyList<String?>(), database.firstColumn("PRAGMA foreign_key_check"))
    }

    private companion object {
        const val DATE = "2026-09-01"

        val QUERIES: Map<LocalTable, String> = mapOf(
            DIARY_ENTRIES to "SELECT target_uid FROM diary_entries",
            QUICK_MARKS to "SELECT target_uid FROM quick_marks",
            SYMPTOM_MARKS to "SELECT target_uid FROM symptom_marks",
            MEDICATION_COURSES to "SELECT target_uid FROM medication_entries",
            TAKEN_LOGS to "SELECT e.target_uid FROM medication_taken_log l INNER JOIN medication_entries e ON e.id = l.medication_entry_id",
            CUSTOM_MEDICATIONS to "SELECT target_uid FROM medication_records WHERE is_custom = 1",
            PREDEFINED_MEDICATIONS to "SELECT target_uid FROM medication_records WHERE is_custom = 0",
            CUSTOM_SYMPTOMS to "SELECT NULL FROM symptom_records WHERE is_custom = 1",
            PREDEFINED_SYMPTOMS to "SELECT NULL FROM symptom_records WHERE is_custom = 0",
            CUSTOM_ICONS to "SELECT NULL FROM custom_icons",
            PENDING_CLEANUPS to "SELECT target_uid FROM pending_remote_cleanups",
        )
    }
}
