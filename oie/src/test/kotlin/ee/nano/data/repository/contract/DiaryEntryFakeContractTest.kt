package ee.nano.data.repository.contract

import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository

class DiaryEntryFakeContractTest : DiaryEntryContract() {

    private val dayMarks = FakeDayMarkRepository()
    private val fake = FakeDiaryEntryRepository(dayMarks = dayMarks)

    override fun createRepository(): IDiaryEntryRepository = fake

    override suspend fun seedDiarySymptom(symptom: DiarySymptom) = fake.insertDiarySymptom(symptom)

    override suspend fun seedAllergen(allergen: AllergenEntry) {
        fake.insertAllergen(allergen)
    }

    override suspend fun seedSymptomMark(mark: SymptomMark) {
        dayMarks.insertSymptomMark(mark)
    }

    override suspend fun seedQuickMark(mark: QuickMark) {
        dayMarks.insertQuickMark(mark)
    }
}
