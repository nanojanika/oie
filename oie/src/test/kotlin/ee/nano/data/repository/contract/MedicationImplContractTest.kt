package ee.nano.data.repository.contract

import ee.nano.data.repository.MedicationRepositoryImpl
import org.junit.Rule

class MedicationImplContractTest : MedicationContract() {

    @get:Rule
    val database = InMemoryDiaryDatabase()

    override fun createRepository() = MedicationRepositoryImpl(database.dao) { CONTRACT_STAMP }
}
