package ee.nano.testsupport

import android.database.sqlite.SQLiteConstraintException
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.repository.IDiaryEntryRepository
import java.util.TreeMap

internal class FakeDiaryEntryRepository(
    entries: List<DiaryEntry> = emptyList(),
    private val dayMarks: FakeDayMarkRepository = FakeDayMarkRepository(),
) : IDiaryEntryRepository {

    private val entryRows = TreeMap(entries.associateBy { it.id })
    private var lastEntryId = entries.maxOfOrNull { it.id } ?: 0L
    private val symptomRows = LinkedHashMap<Pair<Long, Long>, DiarySymptom>()
    private val allergenRows = TreeMap<Long, AllergenEntry>()
    private var lastAllergenId = 0L

    val entries: List<DiaryEntry> get() = entryRows.values.toList()

    override suspend fun insertEntry(entry: DiaryEntry): Long {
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

    fun insertDiarySymptom(ds: DiarySymptom) {
        symptomRows[ds.diaryEntryId to ds.symptomId] = ds
    }

    fun insertAllergen(allergen: AllergenEntry): Long {
        val id = if (allergen.id == 0L) lastAllergenId + 1 else allergen.id
        if (id in allergenRows) throw SQLiteConstraintException("UNIQUE constraint failed: allergen_entries.id")
        allergenRows[id] = allergen.copy(id = id)
        lastAllergenId = maxOf(lastAllergenId, id)
        return id
    }

    override suspend fun getEntryById(id: Long): DiaryEntry? = entryRows[id]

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

    private fun DiaryEntry.isSelfOn(day: String) = targetUid == null && date == day

    private fun DiaryEntry.recordsAnyOf(symptomIds: List<Long>) =
        symptomRows.values.any { it.diaryEntryId == id && it.symptomId in symptomIds }

    private fun entriesIn(startDate: String, endDate: String, targetUid: String?): List<DiaryEntry> =
        entryRows.values.filter { it.targetUid == targetUid && it.date in startDate..endDate }.sortedBy { it.date }
}
