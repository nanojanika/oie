package ee.nano.data.repository.contract

import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.testsupport.LocalRow
import ee.nano.testsupport.LocalTable
import ee.nano.testsupport.LocalTable.*
import kotlinx.coroutines.runBlocking
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.OwnCourseIdentity
import ee.nano.domain.model.SweptTargetCourse
import ee.nano.domain.model.SyncState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

abstract class LocalDataWipeContract : RepositoryContract<ILocalDataWipe>() {

    protected abstract suspend fun seedPerson(targetUid: String?)

    protected abstract suspend fun seedCatalog()

    protected abstract suspend fun rows(): List<LocalRow>

    protected abstract suspend fun seedRecord(name: String, targetUid: String?): Long

    protected abstract suspend fun seedCourse(course: MedicationEntry, logs: List<MedicationTakenLog> = emptyList())

    protected abstract suspend fun seedStatusChange(courseId: Long, targetUid: String?)

    protected abstract suspend fun courseIds(): List<Long>

    protected abstract suspend fun takenLogIds(): List<Long>

    protected abstract suspend fun statusChanges(): List<String>

    private fun personRows(targetUid: String?) = PERSON_TABLES.map { LocalRow(it, targetUid) }

    private val catalogRows = CATALOG_TABLES.map { LocalRow(it, null) }

    private fun seedEveryone() = runBlocking {
        listOf(null, DEP, CHILD).forEach { seedPerson(it) }
        seedCatalog()
    }

    private fun assertRows(expected: List<LocalRow>) = runBlocking {
        assertEquals(expected.sortedWith(ORDER), rows().sortedWith(ORDER))
    }

    @Test
    fun `the seeded rows read back as seeded`() {
        seedEveryone()

        assertRows(personRows(null) + personRows(DEP) + personRows(CHILD) + catalogRows)
    }

    @Test
    fun `clearing all user data leaves only the predefined catalog`() {
        seedEveryone()

        runBlocking { repository.clearAllUserData() }

        assertRows(listOf(LocalRow(PREDEFINED_MEDICATIONS, null), LocalRow(PREDEFINED_SYMPTOMS, null)))
    }

    @Test
    fun `deleting everything for a person leaves self, the other person and the catalog`() {
        seedEveryone()

        runBlocking { repository.deleteAllForTarget(DEP) }

        assertRows(personRows(null) + personRows(CHILD) + catalogRows)
    }

    @Test
    fun `wiping an unlinked child removes every row of theirs and leaves self, the other person and the catalog`() {
        seedEveryone()

        runBlocking { repository.deleteUnlinkedChildData(CHILD) }

        assertRows(personRows(null) + personRows(DEP) + catalogRows)
    }

    @Test
    fun `the row targets are the people other than self with rows, and an unlinked child leaves them`() {
        seedEveryone()
        assertEquals(setOf(DEP, CHILD), runBlocking { repository.rowTargets() })

        runBlocking { repository.deleteUnlinkedChildData(CHILD) }

        assertEquals(setOf(DEP), runBlocking { repository.rowTargets() })
    }

    @Test
    fun `wiping a person with no rows changes nothing`() {
        seedEveryone()

        runBlocking {
            repository.deleteAllForTarget("nobody")
            repository.deleteUnlinkedChildData("nobody")
        }

        assertRows(personRows(null) + personRows(DEP) + personRows(CHILD) + catalogRows)
    }

    @Test
    fun `a person's course deleted elsewhere goes only when SYNCED, theirs, the same course and without an unsent dose, and comes back`() = runBlocking {
        val record = seedRecord("Aerius", CHILD)
        fun row(id: Long, remoteId: Long?, targetUid: String?, state: SyncState = SyncState.SYNCED) =
            MedicationEntry(id = id, medicationId = record, startDate = COURSE_DATE, createdAt = 100, remoteId = remoteId, targetUid = targetUid, syncState = state)
        fun log(id: Long, courseId: Long, state: SyncState) = MedicationTakenLog(id = id, medicationEntryId = courseId, date = COURSE_DATE, syncState = state)
        seedCourse(row(1, remoteId = 9, targetUid = CHILD), listOf(log(61, 1, SyncState.SYNCED)))
        seedCourse(row(2, remoteId = 9, targetUid = DEP))
        seedCourse(row(3, remoteId = 9, targetUid = null))
        seedCourse(row(4, remoteId = 8, targetUid = CHILD, state = SyncState.PENDING))
        seedCourse(row(5, remoteId = null, targetUid = CHILD))
        seedCourse(row(6, remoteId = 7, targetUid = CHILD), listOf(log(62, 6, SyncState.PENDING)))
        seedStatusChange(9, CHILD)
        seedStatusChange(9, DEP)
        fun course(id: Long, createdAt: Long = 100, startDate: String = COURSE_DATE, name: String? = null) = OwnCourseIdentity(id, createdAt, startDate, name)

        val kept = listOf(course(9, createdAt = 200), course(9, createdAt = 200, startDate = "2026-08-01", name = "Aerius"), course(8), course(5), course(7))
        assertEquals(emptyList<SweptTargetCourse>(), repository.deleteSyncedTargetCourses(CHILD, kept))

        val swept = repository.deleteSyncedTargetCourses(CHILD, listOf(course(9, createdAt = 200, name = "Aerius")))
        assertEquals(listOf(1L), swept.map { it.course.id })
        assertEquals(listOf(61L), swept.single().takenLogs.map { it.id })
        assertEquals(listOf(2L, 3L, 4L, 5L, 6L), courseIds().sorted())
        assertEquals(listOf(62L), takenLogIds())
        assertEquals(listOf("9:$DEP"), statusChanges())

        assertTrue(repository.restoreSweptTargetCourse(swept.single()))
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), courseIds().sorted())
        assertEquals(listOf(61L, 62L), takenLogIds().sorted())
        assertFalse("its id is taken now", repository.restoreSweptTargetCourse(swept.single()))
    }

    @Test
    fun `clearing an empty store leaves it empty`() {
        runBlocking { repository.clearAllUserData() }

        assertRows(emptyList())
    }

    protected companion object {
        const val DEP = "dep1"
        const val CHILD = "child1"
        private const val COURSE_DATE = "2026-09-01"

        val PERSON_TABLES: List<LocalTable> = listOf(
            DIARY_ENTRIES, QUICK_MARKS, SYMPTOM_MARKS, CUSTOM_MEDICATIONS, MEDICATION_COURSES, TAKEN_LOGS, PENDING_CLEANUPS,
        )
        val CATALOG_TABLES: List<LocalTable> = listOf(PREDEFINED_MEDICATIONS, PREDEFINED_SYMPTOMS, CUSTOM_SYMPTOMS, CUSTOM_ICONS)

        private val ORDER = compareBy<LocalRow>({ it.table }, { it.targetUid.orEmpty() })
    }
}
