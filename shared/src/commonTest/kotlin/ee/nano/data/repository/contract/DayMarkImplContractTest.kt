package ee.nano.data.repository.contract

import ee.nano.data.repository.DayMarkRepositoryImpl
import kotlin.test.AfterTest
import kotlin.test.BeforeTest

class DayMarkImplContractTest : DayMarkContract() {

    private val database = InMemoryDiaryDatabase()

    @BeforeTest
    fun openDatabase() = database.open()

    @AfterTest
    fun closeDatabase() = database.close()

    override fun createRepository() = DayMarkRepositoryImpl(database.dao) { CONTRACT_STAMP }
}
