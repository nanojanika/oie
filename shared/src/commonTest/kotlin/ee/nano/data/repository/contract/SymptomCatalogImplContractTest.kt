package ee.nano.data.repository.contract

import ee.nano.data.repository.SymptomCatalogRepositoryImpl
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import kotlin.test.AfterTest
import kotlin.test.BeforeTest

class SymptomCatalogImplContractTest : SymptomCatalogContract() {

    private val database = InMemoryDiaryDatabase()

    @BeforeTest
    fun openDatabase() = database.open()

    @AfterTest
    fun closeDatabase() = database.close()

    override fun createRepository() = SymptomCatalogRepositoryImpl(database.dao)

    override suspend fun seedDiaryUse(date: String, vararg symptomIds: Long) {
        val entryId = database.dao.insertEntry(DiaryEntry(date = date))
        symptomIds.forEach { database.dao.insertDiarySymptom(DiarySymptom(entryId, it, 2)) }
    }

    override suspend fun diaryUses(): List<Long> =
        database.firstColumn("SELECT symptom_id FROM diary_symptoms").map { it!!.toLong() }.sorted()
}
