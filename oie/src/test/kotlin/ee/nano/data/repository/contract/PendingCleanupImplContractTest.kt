package ee.nano.data.repository.contract

import ee.nano.data.repository.PendingCleanupRepositoryImpl
import org.junit.Rule

class PendingCleanupImplContractTest : PendingCleanupContract() {

    @get:Rule
    val database = InMemoryDiaryDatabase()

    override fun createRepository() = PendingCleanupRepositoryImpl(database.dao)
}
