package ee.nano.data.repository.contract

import ee.nano.data.repository.DiaryEntryRepositoryImpl
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import org.junit.Rule

class DiaryEntryImplContractTest : DiaryEntryContract() {

    @get:Rule
    val database = InMemoryDiaryDatabase()

    override fun createRepository() = DiaryEntryRepositoryImpl(database.dao)

    override suspend fun seedDiarySymptom(symptom: DiarySymptom) {
        if (database.firstColumn("SELECT id FROM symptom_records WHERE id = ${symptom.symptomId}").isEmpty()) {
            database.dao.insertSymptom(SymptomRecord(id = symptom.symptomId, nameEt = "Sümptom ${symptom.symptomId}", icon = "🤧"))
        }
        database.dao.insertDiarySymptom(symptom)
    }

    override suspend fun seedAllergen(allergen: AllergenEntry) {
        database.dao.insertAllergen(allergen)
    }

    override suspend fun seedSymptomMark(mark: SymptomMark) {
        database.dao.insertSymptomMark(mark)
    }

    override suspend fun seedQuickMark(mark: QuickMark) {
        database.dao.insertQuickMark(mark)
    }
}
