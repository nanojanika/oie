package ee.nano.data.repository.contract

import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository

class SymptomCatalogFakeContractTest : SymptomCatalogContract() {

    private val catalog = FakeSymptomCatalogRepository()
    private val diary = FakeDiaryEntryRepository(catalog = catalog)

    override fun createRepository(): ISymptomCatalogRepository = catalog

    override suspend fun seedDiaryUse(date: String, vararg symptomIds: Long) {
        val entryId = diary.insertEntry(DiaryEntry(date = date))
        symptomIds.forEach { diary.insertDiarySymptom(DiarySymptom(entryId, it, 2)) }
    }

    override suspend fun diaryUses(): List<Long> =
        diary.entries.flatMap { diary.getDiarySymptomsForEntry(it.id) }.map { it.symptomId }.sorted()
}
