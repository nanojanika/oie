package ee.nano.data.repository.contract

import ee.nano.data.repository.MedicationRepositoryImpl
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class MedicationImplContractTest : MedicationContract() {

    private val database = InMemoryDiaryDatabase()

    @BeforeTest
    fun openDatabase() = database.open()

    @AfterTest
    fun closeDatabase() = database.close()

    @Test
    fun `a course whose doses cannot all be stored is not stored either`() = runTest {
        val medicationId = repository.insertMedicationWithFreshId(MedicationRecord(name = "Aerius")).id
        val dose = MedicationTakenLog(medicationEntryId = 0, date = "2026-05-04")
        val breaksAtSecondDose = object : AbstractList<MedicationTakenLog>() {
            override val size = 2
            override fun get(index: Int) = if (index == 0) dose else error("the second dose cannot be read")
        }

        assertFailsWith<IllegalStateException> {
            database.dao.insertCourseWithTakenLogs(MedicationEntry(id = 500, medicationId = medicationId, startDate = "2026-05-04"), breaksAtSecondDose)
        }

        assertNull(database.dao.getMedicationEntry(500))
    }

    override fun createRepository() = MedicationRepositoryImpl(database.dao) { CONTRACT_STAMP }
}
