package ee.nano.data.repository.contract

import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DIARY_ENTRY
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.testsupport.FakeLocalDataWipe
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.LocalRow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LocalDataWipeFakeContractTest : LocalDataWipeContract() {

    private val queue = FakePendingCleanupRepository()
    private val medications = FakeMedicationRepository()
    private val fake = FakeLocalDataWipe(pendingCleanups = queue, medications = medications)

    override fun createRepository(): ILocalDataWipe = fake

    override suspend fun seedPerson(targetUid: String?) = fake.seed(PERSON_TABLES.map { LocalRow(it, targetUid) })

    override suspend fun seedCatalog() = fake.seed(CATALOG_TABLES.map { LocalRow(it, null) })

    override suspend fun rows() = fake.rows

    override suspend fun seedRecord(name: String, targetUid: String?): Long =
        medications.insertMedicationWithFreshId(MedicationRecord(name = name, isCustom = true, targetUid = targetUid)).id

    override suspend fun seedCourse(course: MedicationEntry, logs: List<MedicationTakenLog>) {
        medications.insertMedicationEntryWithFreshId(course)
        logs.forEach { medications.insertMedicationTakenLog(it) }
    }

    override suspend fun seedStatusChange(courseId: Long, targetUid: String?) {
        queue.insertPendingRemoteCleanup(
            PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_MEDICATION_STATUS_ACTIVE, loserId = courseId, survivorId = 0, targetUid = targetUid)
        )
    }

    override suspend fun courseIds(): List<Long> = medications.entries.map { it.id }

    override suspend fun takenLogIds(): List<Long> = medications.takenLogs.map { it.id }

    override suspend fun statusChanges(): List<String> = queue.cleanups.map { "${it.loserId}:${it.targetUid.orEmpty()}" }

    @Test
    fun `each wipe empties the linked queue's rows of its scope - and only the queue's own calls are logged`() = runTest {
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
