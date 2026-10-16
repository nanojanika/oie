package ee.nano.data.repository.contract

import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.testsupport.LocalRow
import ee.nano.testsupport.LocalTable
import ee.nano.testsupport.LocalTable.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

abstract class LocalDataWipeContract : RepositoryContract<ILocalDataWipe>() {

    protected abstract suspend fun seedPerson(targetUid: String?)

    protected abstract suspend fun seedCatalog()

    protected abstract suspend fun rows(): List<LocalRow>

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
    fun `clearing an empty store leaves it empty`() {
        runBlocking { repository.clearAllUserData() }

        assertRows(emptyList())
    }

    protected companion object {
        const val DEP = "dep1"
        const val CHILD = "child1"

        val PERSON_TABLES: List<LocalTable> = listOf(
            DIARY_ENTRIES, QUICK_MARKS, SYMPTOM_MARKS, CUSTOM_MEDICATIONS, MEDICATION_COURSES, TAKEN_LOGS, PENDING_CLEANUPS,
        )
        val CATALOG_TABLES: List<LocalTable> = listOf(PREDEFINED_MEDICATIONS, PREDEFINED_SYMPTOMS, CUSTOM_SYMPTOMS, CUSTOM_ICONS)

        private val ORDER = compareBy<LocalRow>({ it.table }, { it.targetUid.orEmpty() })
    }
}
