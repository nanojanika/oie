package ee.nano.data.repository.contract

import ee.nano.data.repository.LocalDataWipeImpl
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.DiaryEntry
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
import org.junit.Assert.assertEquals
import org.junit.Rule

class LocalDataWipeImplContractTest : LocalDataWipeContract() {

    @get:Rule
    val database = InMemoryDiaryDatabase()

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
        assertEquals("tables with orphaned rows", emptyList<String?>(), database.firstColumn("PRAGMA foreign_key_check"))
        return QUERIES.flatMap { (table, sql) -> database.firstColumn(sql).map { LocalRow(table, it) } }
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
