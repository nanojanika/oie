package ee.nano.data.repository.contract

import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository

class DiaryEntryFakeContractTest : DiaryEntryContract() {

    private val dayMarks = FakeDayMarkRepository()
    private val catalog = FakeSymptomCatalogRepository()
    private val cleanups = FakePendingCleanupRepository()
    private val fake = FakeDiaryEntryRepository(dayMarks = dayMarks, catalog = catalog, pendingCleanups = cleanups)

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

    override suspend fun queuedCleanups(): List<PendingRemoteCleanup> = cleanups.cleanups
}
