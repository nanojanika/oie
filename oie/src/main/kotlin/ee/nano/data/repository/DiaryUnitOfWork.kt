package ee.nano.data.repository

import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom

class DiaryUnitOfWork(private val dao: DiaryDao) {

    suspend fun saveOrUpdateEntry(
        existingEntry: DiaryEntry?,
        newEntry: DiaryEntry,
        selectedSymptoms: Map<Long, Int>,
        allergens: List<AllergenEntry>
    ): Long {
        val entryId = existingEntry.replaceWith(newEntry) ?: dao.insertEntry(newEntry)
        selectedSymptoms.saveFor(entryId)
        allergens.saveFor(entryId)
        return entryId
    }

    suspend fun deleteEntryWithRelations(entry: DiaryEntry) = dao.deleteEntry(entry)

    private suspend fun DiaryEntry?.replaceWith(newEntry: DiaryEntry): Long? {
        val entry = this ?: return null
        dao.updateEntry(newEntry)
        dao.deleteDiarySymptomsByEntry(entry.id)
        dao.deleteAllergensByEntry(entry.id)
        return entry.id
    }

    private suspend fun Map<Long, Int>.saveFor(entryId: Long) = forEach { (symptomId, severity) ->
        dao.insertDiarySymptom(DiarySymptom(entryId, symptomId, severity))
    }

    private suspend fun List<AllergenEntry>.saveFor(entryId: Long) = forEach { allergen ->
        dao.insertAllergen(allergen.copy(diaryEntryId = entryId, id = 0))
    }
}
