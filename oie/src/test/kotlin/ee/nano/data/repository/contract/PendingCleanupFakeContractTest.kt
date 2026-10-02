package ee.nano.data.repository.contract

import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.testsupport.FakePendingCleanupRepository

class PendingCleanupFakeContractTest : PendingCleanupContract() {
    override fun createRepository(): IPendingCleanupRepository = FakePendingCleanupRepository()
}
