package ee.nano.data.local

import android.database.sqlite.SQLiteConstraintException
import androidx.room3.Room
import androidx.room3.useReaderConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DiaryEntry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SelfDiaryEntryGuardTest {

    private lateinit var db: DiaryDatabase
    private lateinit var dao: DiaryDao

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, DiaryDatabase::class.java)
            .setDriver(AndroidSQLiteDriver())
            .addCallback(DiaryDatabase.Companion.PrepopulateCallback())
            .allowMainThreadQueries()
            .build()
        dao = db.diaryDao()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun productionBuilder_freshFileHasBothEntryGuardTriggers() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(FRESH_DB)
        val fresh = DiaryDatabase.buildDatabase(AndroidDatabaseBuilderFactory(context).builder(FRESH_DB), AndroidSQLiteDriver())
        try {
            fresh.diaryDao().getEntryCount(null)
            val triggers = fresh.triggerNames()
            assertTrue(triggers.toString(), triggers.containsAll(ENTRY_TRIGGERS))
        } finally {
            fresh.close()
            context.deleteDatabase(FRESH_DB)
        }
    }

    @Test
    fun freshDatabase_installsBothEntryGuardTriggers() = runBlocking {
        val triggers = db.triggerNames()
        assertTrue(triggers.toString(), triggers.containsAll(ENTRY_TRIGGERS))
    }

    @Test
    fun insertTrigger_rejectsASecondSelfEntryButAllowsLinkedPeople() = runBlocking {
        dao.insertEntry(DiaryEntry(date = DATE, notes = "first"))
        dao.insertEntry(DiaryEntry(date = DATE, targetUid = "child-a"))
        dao.insertEntry(DiaryEntry(date = DATE, targetUid = "child-b"))

        assertGuardAborts("a second self entry with a generated id") { dao.insertEntry(DiaryEntry(date = DATE, notes = "second")) }
        assertGuardAborts("a second self entry with its own id") { dao.insertEntry(DiaryEntry(id = 9, date = DATE, notes = "third")) }

        assertEquals(listOf("first"), dao.getEntriesForDate(DATE, null).map { it.notes })
        assertEquals(1, dao.getEntryCount(null))
        assertEquals(1, dao.getEntryCount("child-a"))
        assertEquals(1, dao.getEntryCount("child-b"))
    }

    @Test
    fun updateTrigger_rejectsMovingASelfEntryOntoAnOccupiedDate() = runBlocking {
        dao.insertEntry(DiaryEntry(date = DATE, notes = "held"))
        val movedId = dao.insertEntry(DiaryEntry(date = OTHER_DATE, notes = "moved"))

        assertGuardAborts("moving a self entry onto a held date") {
            dao.updateEntry(DiaryEntry(id = movedId, date = DATE, notes = "moved"))
        }

        assertEquals(listOf("held"), dao.getEntriesForDate(DATE, null).map { it.notes })
        assertEquals(listOf("moved"), dao.getEntriesForDate(OTHER_DATE, null).map { it.notes })
    }

    @Test
    fun updateTrigger_rejectsTurningALinkedEntryIntoASecondSelfEntry() = runBlocking {
        dao.insertEntry(DiaryEntry(date = DATE, notes = "self"))
        val childId = dao.insertEntry(DiaryEntry(date = DATE, targetUid = "child-a", notes = "child"))

        assertGuardAborts("re-targeting a linked entry to the owner on a held date") {
            dao.updateEntry(DiaryEntry(id = childId, date = DATE, targetUid = null, notes = "child"))
        }

        assertEquals(listOf("self"), dao.getEntriesForDate(DATE, null).map { it.notes })
        assertEquals(listOf("child"), dao.getEntriesForDate(DATE, "child-a").map { it.notes })
    }

    @Test
    fun updateTrigger_allowsAMoveOrReTargetOntoADateWithNoSelfEntry() = runBlocking {
        dao.insertEntry(DiaryEntry(date = DATE, targetUid = "child-a", notes = "child"))
        val movedId = dao.insertEntry(DiaryEntry(date = OTHER_DATE, notes = "self"))
        val childId = dao.insertEntry(DiaryEntry(date = THIRD_DATE, targetUid = "child-b", notes = "child-b"))

        dao.updateEntry(DiaryEntry(id = movedId, date = DATE, notes = "self"))
        dao.updateEntry(DiaryEntry(id = childId, date = THIRD_DATE, targetUid = null, notes = "child-b"))

        assertEquals(listOf("self"), dao.getEntriesForDate(DATE, null).map { it.notes })
        assertEquals(listOf("child"), dao.getEntriesForDate(DATE, "child-a").map { it.notes })
        assertEquals(listOf("child-b"), dao.getEntriesForDate(THIRD_DATE, null).map { it.notes })
    }

    @Test
    fun insertTrigger_treatsAnEmptyTargetAsALinkedPersonNotTheOwner() = runBlocking {
        dao.insertEntry(DiaryEntry(date = DATE, notes = "self"))
        dao.insertEntry(DiaryEntry(date = DATE, targetUid = "", notes = "empty"))

        assertEquals(listOf("self"), dao.getEntriesForDate(DATE, null).map { it.notes })
        assertEquals(listOf("empty"), dao.getEntriesForDate(DATE, "").map { it.notes })
    }

    @Test
    fun updateTrigger_allowsEditingAndMovingTheOneSelfEntry() = runBlocking {
        val id = dao.insertEntry(DiaryEntry(date = DATE))

        dao.updateEntry(DiaryEntry(id = id, date = DATE, notes = "itchy"))
        assertEquals("itchy", dao.getEntryById(id)?.notes)

        dao.updateEntry(DiaryEntry(id = id, date = OTHER_DATE, notes = "itchy"))
        assertEquals(OTHER_DATE, dao.getEntryById(id)?.date)
    }

    private suspend fun assertGuardAborts(what: String, write: suspend () -> Unit) {
        try {
            write()
            fail("$what must be rejected")
        } catch (expected: SQLiteConstraintException) {
            val message = expected.message.orEmpty()
            assertTrue(message, message.contains(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE))
            assertTrue(message, DayRecordConstraints.isOneEntryPerDateViolation(expected))
        }
    }

    private suspend fun DiaryDatabase.triggerNames(): List<String> = useReaderConnection { connection ->
        connection.usePrepared("SELECT name FROM sqlite_master WHERE type = 'trigger'") { s ->
            buildList { while (s.step()) add(s.getText(0)) }
        }
    }

    private companion object {
        const val DATE = "2026-05-03"
        const val OTHER_DATE = "2026-05-04"
        const val THIRD_DATE = "2026-05-05"
        const val FRESH_DB = "entry-guard-test-pollen_diary.db"
        val ENTRY_TRIGGERS = listOf("diary_entries_one_self_entry_per_date_insert", "diary_entries_one_self_entry_per_date_update")
    }
}
