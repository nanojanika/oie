package ee.nano.data.repository.contract

import ee.nano.data.repository.DiaryEntryRepositoryImpl
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import kotlin.test.AfterTest
import kotlin.test.BeforeTest

class DiaryEntryImplContractTest : DiaryEntryContract() {

    private val database = InMemoryDiaryDatabase()

    @BeforeTest
    fun openDatabase() = database.open()

    @AfterTest
    fun closeDatabase() = database.close()

    override fun createRepository() = DiaryEntryRepositoryImpl(database.dao) { CONTRACT_STAMP }

    override suspend fun seedSymptomRecord(symptomId: Long) {
        if (database.firstColumn("SELECT id FROM symptom_records WHERE id = $symptomId").isEmpty()) {
            database.dao.insertSymptom(SymptomRecord(id = symptomId, nameEt = "Sümptom $symptomId", icon = "🤧"))
        }
    }

    override suspend fun seedSymptomMark(mark: SymptomMark) {
        database.dao.insertSymptomMark(mark)
    }

    override suspend fun seedQuickMark(mark: QuickMark) {
        database.dao.insertQuickMark(mark)
    }

    override suspend fun queuedCleanups(): List<PendingRemoteCleanup> = database.dao.getPendingRemoteCleanups()
}
