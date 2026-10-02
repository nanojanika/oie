package ee.nano.data.repository.contract

import ee.nano.data.repository.SymptomCatalogRepositoryImpl
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomRecord
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SymptomCatalogImplContractTest : SymptomCatalogContract() {

    @get:Rule
    val database = InMemoryDiaryDatabase()

    override fun createRepository() = SymptomCatalogRepositoryImpl(database.dao)

    @Test
    fun `a delete also drops the diary entries' use of the symptom and keeps the others`() = runBlocking {
        val dao = database.dao
        val deleted = repository.insertSymptom(SymptomRecord(nameEt = "Peavalu", icon = "🤕", isCustom = true))
        val kept = repository.insertSymptom(SymptomRecord(nameEt = "Nohu", icon = "🤧"))
        val entryId = dao.insertEntry(DiaryEntry(date = "2026-09-01"))
        dao.insertDiarySymptom(DiarySymptom(entryId, deleted, 3))
        dao.insertDiarySymptom(DiarySymptom(entryId, kept, 2))

        repository.deleteSymptomWithJunctions(SymptomRecord(id = deleted, nameEt = "Peavalu", icon = "🤕", isCustom = true))

        assertEquals(listOf(kept.toString()), database.firstColumn("SELECT symptom_id FROM diary_symptoms"))
    }
}
