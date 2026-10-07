package ee.nano.data.repository.contract

import ee.nano.data.repository.DayMarkRepositoryImpl
import org.junit.Rule

class DayMarkImplContractTest : DayMarkContract() {

    @get:Rule
    val database = InMemoryDiaryDatabase()

    override fun createRepository() = DayMarkRepositoryImpl(database.dao) { CONTRACT_STAMP }
}
