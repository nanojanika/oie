package ee.nano.data.repository.contract

import androidx.sqlite.SQLiteException
import ee.nano.data.repository.DayMarkRepositoryImpl
import ee.nano.data.repository.PendingCleanupRepositoryImpl
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_SYMPTOM_MARK
import ee.nano.domain.model.SymptomMark
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PendingCleanupImplContractTest : PendingCleanupContract() {

    private val database = InMemoryDiaryDatabase()

    @BeforeTest
    fun openDatabase() = database.open()

    @AfterTest
    fun closeDatabase() = database.close()

    override fun createRepository() = PendingCleanupRepositoryImpl(database.dao)

    @Test
    fun `a row whose tombstone cannot be stored stays in the diary`() = runTest {
        val marks = DayMarkRepositoryImpl(database.dao)
        val markId = marks.insertSymptomMark(SymptomMark(date = "2026-05-04", notes = "🤧"))
        val mark = checkNotNull(database.dao.getSymptomMarkById(markId))
        val taken = repository.insertPendingRemoteCleanup(PendingRemoteCleanup.tombstone(KIND_DELETE_SYMPTOM_MARK, 9, null, 1L))

        assertFailsWith<SQLiteException> {
            repository.insertPendingRemoteCleanupsAfter {
                marks.deleteSymptomMark(mark)
                listOf(PendingRemoteCleanup.tombstone(KIND_DELETE_SYMPTOM_MARK, markId, null, 1L).copy(id = taken))
            }
        }

        assertEquals(mark, database.dao.getSymptomMarkById(markId))
        assertEquals(listOf(9L), repository.getPendingRemoteCleanups().map { it.loserId })
    }
}
