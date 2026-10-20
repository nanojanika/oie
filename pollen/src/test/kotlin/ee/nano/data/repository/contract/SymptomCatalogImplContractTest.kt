package ee.nano.data.repository.contract

import ee.nano.data.repository.SymptomCatalogRepositoryImpl
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import org.junit.Rule

class SymptomCatalogImplContractTest : SymptomCatalogContract() {

    @get:Rule
    val database = InMemoryDiaryDatabase()

    override fun createRepository() = SymptomCatalogRepositoryImpl(database.dao)

    override suspend fun seedDiaryUse(date: String, vararg symptomIds: Long) {
        val entryId = database.dao.insertEntry(DiaryEntry(date = date))
        symptomIds.forEach { database.dao.insertDiarySymptom(DiarySymptom(entryId, it, 2)) }
    }

    override suspend fun diaryUses(): List<Long> =
        database.firstColumn("SELECT symptom_id FROM diary_symptoms").map { it!!.toLong() }.sorted()
}
