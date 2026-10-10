package ee.nano.testsupport

import android.database.sqlite.SQLiteConstraintException
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithRows
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import java.util.TreeMap

internal class FakeDiaryEntryRepository(
    entries: List<DiaryEntry> = emptyList(),
    private val dayMarks: FakeDayMarkRepository = FakeDayMarkRepository(),
    private val catalog: FakeSymptomCatalogRepository? = null,
    private val pendingCleanups: IPendingCleanupRepository? = null,
) : IDiaryEntryRepository {

    private val entryRows = TreeMap<Long, DiaryEntry>()
    private var lastEntryId = 0L
    private val symptomRows = LinkedHashMap<Pair<Long, Long>, DiarySymptom>()
    private val allergenRows = TreeMap<Long, AllergenEntry>()
    private var lastAllergenId = 0L

    init {
        entries.forEach { insertEntryRow(it) }
        catalog?.onSymptomRemoved { symptomId -> symptomRows.keys.removeAll { it.second == symptomId } }
    }

    val entries: List<DiaryEntry> get() = entryRows.values.toList()

    override suspend fun insertEntry(entry: DiaryEntry): Long = insertEntryRow(entry)

    private fun insertEntryRow(entry: DiaryEntry): Long {
        if (entry.targetUid == null && entryRows.values.any { it.isSelfOn(entry.date) && (entry.id == 0L || it.id != entry.id) }) {
            throw SQLiteConstraintException(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE)
        }
        val id = if (entry.id == 0L) lastEntryId + 1 else entry.id
        if (id in entryRows) throw SQLiteConstraintException("UNIQUE constraint failed: diary_entries.id")
        if (entry.targetUid != null && entryRows.values.any { it.targetUid == entry.targetUid && it.date == entry.date }) {
            throw SQLiteConstraintException("UNIQUE constraint failed: diary_entries.date, diary_entries.target_uid")
        }
        entryRows[id] = entry.copy(id = id)
        lastEntryId = maxOf(lastEntryId, id)
        return id
    }

    override suspend fun updateEntry(entry: DiaryEntry) {
        if (entry.id !in entryRows) return
        if (entry.targetUid == null && entryRows.values.any { it.isSelfOn(entry.date) && it.id != entry.id }) {
            throw SQLiteConstraintException(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE)
        }
        if (entry.targetUid != null && entryRows.values.any { it.id != entry.id && it.targetUid == entry.targetUid && it.date == entry.date }) {
            throw SQLiteConstraintException("UNIQUE constraint failed: diary_entries.date, diary_entries.target_uid")
        }
        entryRows[entry.id] = entry
    }

    override suspend fun deleteEntry(entry: DiaryEntry) {
        if (entryRows.remove(entry.id) == null) return
        deleteDiarySymptomsByEntry(entry.id)
        deleteAllergensByEntry(entry.id)
    }

    override suspend fun getEntriesForDate(date: String, targetUid: String?): List<DiaryEntry> =
        entryRows.values.filter { it.targetUid == targetUid && it.date == date }.sortedByDescending { it.createdAt }

    override suspend fun getDatesWithEntries(yearMonth: String, targetUid: String?): List<String> =
        entryRows.values.filter { it.targetUid == targetUid && it.date.startsWith("$yearMonth-") }.map { it.date }.distinct()

    override suspend fun insertDiarySymptom(ds: DiarySymptom) {
        requireEntry(ds.diaryEntryId)
        if (catalog != null && !catalog.hasSymptom(ds.symptomId)) throw SQLiteConstraintException(FOREIGN_KEY_FAILED)
        symptomRows[ds.diaryEntryId to ds.symptomId] = ds
    }

    override suspend fun getDiarySymptomsForEntry(entryId: Long): List<DiarySymptom> =
        symptomRows.values.filter { it.diaryEntryId == entryId }

    override suspend fun deleteDiarySymptom(entryId: Long, symptomId: Long) {
        symptomRows.remove(entryId to symptomId)
    }

    override suspend fun deleteDiarySymptomsByEntry(entryId: Long) {
        symptomRows.keys.removeAll { it.first == entryId }
    }

    override suspend fun insertAllergen(allergen: AllergenEntry): Long {
        requireEntry(allergen.diaryEntryId)
        val id = if (allergen.id == 0L) lastAllergenId + 1 else allergen.id
        if (id in allergenRows) throw SQLiteConstraintException("UNIQUE constraint failed: allergen_entries.id")
        allergenRows[id] = allergen.copy(id = id)
        lastAllergenId = maxOf(lastAllergenId, id)
        return id
    }

    override suspend fun getAllergensForEntryOnce(entryId: Long): List<AllergenEntry> =
        allergenRows.values.filter { it.diaryEntryId == entryId }

    override suspend fun deleteAllergensByEntry(entryId: Long) {
        allergenRows.values.removeAll { it.diaryEntryId == entryId }
    }

    override suspend fun replaceEntryRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>) {
        DayRecordConstraints.requireOwnRows(entry, symptoms, allergens)
        transaction {
            updateEntry(entry)
            deleteDiarySymptomsByEntry(entry.id)
            deleteAllergensByEntry(entry.id)
            symptoms.forEach { insertDiarySymptom(it) }
            allergens.forEach { insertAllergen(it) }
        }
    }

    override suspend fun insertEntryWithRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>): Long =
        transaction {
            val id = insertEntry(entry)
            symptoms.forEach { insertDiarySymptom(it.copy(diaryEntryId = id)) }
            allergens.forEach { insertAllergen(it.copy(diaryEntryId = id)) }
            id
        }

    override suspend fun replaceEntryRowsQueuingCleanup(
        entry: DiaryEntry,
        symptoms: List<DiarySymptom>,
        allergens: List<AllergenEntry>,
        cleanup: PendingRemoteCleanup,
    ) {
        val queue = checkNotNull(pendingCleanups) { "construct the fake with pendingCleanups to queue a cleanup" }
        replaceEntryRows(entry, symptoms, allergens)
        queue.insertPendingRemoteCleanup(cleanup)
    }

    override suspend fun updateEntryWithSymptom(entry: DiaryEntry, symptom: DiarySymptom) {
        DayRecordConstraints.requireOwnRows(entry, listOf(symptom), emptyList())
        transaction {
            updateEntry(entry)
            insertDiarySymptom(symptom)
        }
    }

    override suspend fun removeDiarySymptomOrEmptyEntry(entry: DiaryEntry, symptomId: Long): Boolean = transaction {
        val entryId = entry.id
        deleteDiarySymptom(entryId, symptomId)
        val stored = entryRows[entryId]
        val empty = stored != null && getDiarySymptomsForEntry(entryId).isEmpty() && getAllergensForEntryOnce(entryId).isEmpty() && stored.notes.isBlank()
        if (empty) deleteEntry(stored)
        empty
    }

    private suspend fun <T> transaction(block: suspend () -> T): T {
        val entriesBefore = TreeMap(entryRows)
        val symptomsBefore = LinkedHashMap(symptomRows)
        val allergensBefore = TreeMap(allergenRows)
        val lastEntryIdBefore = lastEntryId
        val lastAllergenIdBefore = lastAllergenId
        try {
            return block()
        } catch (e: Throwable) {
            entryRows.clear(); entryRows.putAll(entriesBefore)
            symptomRows.clear(); symptomRows.putAll(symptomsBefore)
            allergenRows.clear(); allergenRows.putAll(allergensBefore)
            lastEntryId = lastEntryIdBefore
            lastAllergenId = lastAllergenIdBefore
            throw e
        }
    }

    override suspend fun getEntryById(id: Long): DiaryEntry? = entryRows[id]

    override suspend fun getEntryWithRows(id: Long): DiaryEntryWithRows? = entryRows[id]?.let { withRows(it) }

    override suspend fun getEntryWithRowsForDate(date: String, targetUid: String?): DiaryEntryWithRows? =
        getEntriesForDate(date, targetUid).firstOrNull()?.let { withRows(it) }

    private fun withRows(entry: DiaryEntry) = DiaryEntryWithRows(
        entry,
        symptomRows.values.filter { it.diaryEntryId == entry.id },
        allergenRows.values.filter { it.diaryEntryId == entry.id },
    )

    override suspend fun getEntriesInRange(startDate: String, endDate: String, targetUid: String?): List<DiaryEntry> =
        entriesIn(startDate, endDate, targetUid)

    override suspend fun hasAnyDiaryData(targetUid: String?): Boolean =
        entryRows.values.any { it.targetUid == targetUid } ||
            dayMarks.symptomMarks.any { it.targetUid == targetUid } ||
            dayMarks.quickMarks.any { it.targetUid == targetUid }

    override suspend fun getDiarySymptomsInRange(start: String, end: String, targetUid: String?): List<DiarySymptom> {
        val ids = entriesIn(start, end, targetUid).map { it.id }.toSet()
        return symptomRows.values.filter { it.diaryEntryId in ids }
    }

    override suspend fun getAllergensInRange(start: String, end: String, targetUid: String?): List<AllergenEntry> {
        val ids = entriesIn(start, end, targetUid).map { it.id }.toSet()
        return allergenRows.values.filter { it.diaryEntryId in ids }
    }

    override suspend fun getEntriesWithSymptomsInRange(
        symptomIds: List<Long>,
        startDate: String,
        endDate: String,
        targetUid: String?,
    ): List<DiaryEntry> = entriesIn(startDate, endDate, targetUid).filter { it.recordsAnyOf(symptomIds) }

    override suspend fun getDatesWithSymptomsInRange(
        symptomIds: List<Long>,
        startDate: String,
        endDate: String,
        targetUid: String?,
    ): List<String> = getEntriesWithSymptomsInRange(symptomIds, startDate, endDate, targetUid).map { it.date }.distinct()

    private fun requireEntry(entryId: Long) {
        if (entryId !in entryRows) throw SQLiteConstraintException(FOREIGN_KEY_FAILED)
    }

    private fun DiaryEntry.isSelfOn(day: String) = targetUid == null && date == day

    private fun DiaryEntry.recordsAnyOf(symptomIds: List<Long>) =
        symptomRows.values.any { it.diaryEntryId == id && it.symptomId in symptomIds }

    private fun entriesIn(startDate: String, endDate: String, targetUid: String?): List<DiaryEntry> =
        entryRows.values.filter { it.targetUid == targetUid && it.date in startDate..endDate }.sortedBy { it.date }

    private companion object {
        const val FOREIGN_KEY_FAILED = "FOREIGN KEY constraint failed"
    }
}
