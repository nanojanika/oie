package ee.nano.data.repository.contract

import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository

class DiaryEntryFakeContractTest : DiaryEntryContract() {

    private val dayMarks = FakeDayMarkRepository()
    private val catalog = FakeSymptomCatalogRepository()
    private val fake = FakeDiaryEntryRepository(dayMarks = dayMarks, catalog = catalog)

    override fun createRepository(): IDiaryEntryRepository = fake

    override suspend fun seedSymptomRecord(symptomId: Long) {
        if (!catalog.hasSymptom(symptomId)) catalog.insertSymptom(SymptomRecord(id = symptomId, nameEt = "Sümptom $symptomId", icon = "🤧"))
    }

    override suspend fun seedSymptomMark(mark: SymptomMark) {
        dayMarks.insertSymptomMark(mark)
    }

    override suspend fun seedQuickMark(mark: QuickMark) {
        dayMarks.insertQuickMark(mark)
    }
}
