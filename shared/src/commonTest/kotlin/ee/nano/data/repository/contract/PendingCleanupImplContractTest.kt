package ee.nano.data.repository.contract

import ee.nano.data.repository.PendingCleanupRepositoryImpl
import kotlin.test.AfterTest
import kotlin.test.BeforeTest

class PendingCleanupImplContractTest : PendingCleanupContract() {

    private val database = InMemoryDiaryDatabase()

    @BeforeTest
    fun openDatabase() = database.open()

    @AfterTest
    fun closeDatabase() = database.close()

    override fun createRepository() = PendingCleanupRepositoryImpl(database.dao)
}
