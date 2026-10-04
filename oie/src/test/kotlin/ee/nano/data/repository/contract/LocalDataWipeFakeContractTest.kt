package ee.nano.data.repository.contract

import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DIARY_ENTRY
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.testsupport.FakeLocalDataWipe
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.LocalRow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalDataWipeFakeContractTest : LocalDataWipeContract() {

    private val queue = FakePendingCleanupRepository()
    private val fake = FakeLocalDataWipe(pendingCleanups = queue)

    override fun createRepository(): ILocalDataWipe = fake

    override suspend fun seedPerson(targetUid: String?) = fake.seed(PERSON_TABLES.map { LocalRow(it, targetUid) })

    override suspend fun seedCatalog() = fake.seed(CATALOG_TABLES.map { LocalRow(it, null) })

    override suspend fun rows() = fake.rows

    @Test
    fun `each wipe empties the linked queue's rows of its scope, and only the queue's own calls are logged`() = runBlocking {
        listOf(null, DEP, CHILD, CHILD).forEachIndexed { i, uid ->
            queue.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = KIND_DIARY_ENTRY, loserId = i + 10L, survivorId = 1, targetUid = uid))
        }

        repository.deleteUnlinkedChildData(CHILD)
        assertEquals(listOf(null, DEP), queue.cleanups.map { it.targetUid })
        repository.deleteAllForTarget(DEP)
        assertEquals(listOf<String?>(null), queue.cleanups.map { it.targetUid })
        repository.clearAllUserData()
        assertEquals(emptyList<PendingRemoteCleanup>(), queue.cleanups)

        assertEquals(List(4) { "insertPendingRemoteCleanup" }, queue.calls.map { it.name })
    }
}
