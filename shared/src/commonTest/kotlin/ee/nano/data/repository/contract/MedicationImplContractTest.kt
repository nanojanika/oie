package ee.nano.data.repository.contract

import ee.nano.data.repository.MedicationRepositoryImpl
import kotlin.test.AfterTest
import kotlin.test.BeforeTest

class MedicationImplContractTest : MedicationContract() {

    private val database = InMemoryDiaryDatabase()

    @BeforeTest
    fun openDatabase() = database.open()

    @AfterTest
    fun closeDatabase() = database.close()

    override fun createRepository() = MedicationRepositoryImpl(database.dao) { CONTRACT_STAMP }
}
