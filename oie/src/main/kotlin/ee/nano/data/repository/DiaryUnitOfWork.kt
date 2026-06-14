package ee.nano.data.repository

import ee.nano.data.local.DiaryDao
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom

class DiaryUnitOfWork(private val dao: DiaryDao) {

    suspend fun saveOrUpdateEntry(
        dateStr:          String,
        existingEntry:    DiaryEntry?,
        newEntry:         DiaryEntry,
        selectedSymptoms: Map<Long, Int>,
        allergens:        List<AllergenEntry>
    ): Long {
        val entryId: Long
        if (existingEntry != null) {
            dao.updateEntry(newEntry)
            entryId = existingEntry.id
            dao.deleteDiarySymptomsByEntry(entryId)
            dao.deleteAllergensByEntry(entryId)
        } else {
            entryId = dao.insertEntry(newEntry)
        }
        selectedSymptoms.forEach { (sid, sev) ->
            dao.insertDiarySymptom(DiarySymptom(entryId, sid, sev))
        }
        allergens.forEach { a ->
            dao.insertAllergen(a.copy(diaryEntryId = entryId, id = 0))
        }
        return entryId
    }

    suspend fun deleteEntryWithRelations(entry: DiaryEntry) {
        dao.deleteEntry(entry)
    }
}
