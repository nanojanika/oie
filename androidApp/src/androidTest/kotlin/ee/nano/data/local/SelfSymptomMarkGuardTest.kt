package ee.nano.data.local

import android.database.sqlite.SQLiteConstraintException
import androidx.room3.Room
import androidx.room3.useReaderConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ee.nano.domain.model.SymptomMark
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SelfSymptomMarkGuardTest {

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
    fun productionBuilder_freshFileHasBothDayMarkGuardTriggers() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(FRESH_DB)
        val fresh = DiaryDatabase.buildDatabase(AndroidDatabaseBuilderFactory(context).builder(FRESH_DB), AndroidSQLiteDriver())
        try {
            fresh.diaryDao().getSymptomMarkCount(null)
            val triggers = fresh.useReaderConnection { connection ->
                connection.usePrepared("SELECT name FROM sqlite_master WHERE type = 'trigger'") { s ->
                    buildList { while (s.step()) add(s.getText(0)) }
                }
            }
            assertTrue(triggers.toString(), triggers.containsAll(MARK_TRIGGERS))
        } finally {
            fresh.close()
            context.deleteDatabase(FRESH_DB)
        }
    }

    @Test
    fun freshDatabase_rejectsASecondSelfMarkButAllowsLinkedPeople() = runBlocking {
        dao.insertSymptomMark(SymptomMark(id = 1, date = DATE))
        dao.insertSymptomMark(SymptomMark(id = 2, date = DATE, targetUid = "child-a"))
        dao.insertSymptomMark(SymptomMark(id = 3, date = DATE, targetUid = "child-b"))

        try {
            dao.insertSymptomMark(SymptomMark(id = 4, date = DATE))
            fail("a second self mark on one date must be rejected")
        } catch (expected: SQLiteConstraintException) {
        }

        assertEquals(1, dao.getSymptomMarkCount(null))
        assertEquals(1, dao.getSymptomMarkCount("child-a"))
        assertEquals(1, dao.getSymptomMarkCount("child-b"))
    }

    @Test
    fun freshDatabase_allowsEditingTheOneSelfMark() = runBlocking {
        dao.insertSymptomMark(SymptomMark(id = 1, date = DATE))
        dao.updateSymptomMark(SymptomMark(id = 1, date = DATE, notes = "itchy"))

        assertEquals("itchy", dao.getSymptomMarkForDate(DATE, null)?.notes)
    }

    private companion object {
        const val DATE = "2026-05-03"
        const val FRESH_DB = "mark-guard-test-pollen_diary.db"
        val MARK_TRIGGERS = listOf("symptom_marks_one_self_mark_per_date_insert", "symptom_marks_one_self_mark_per_date_update")
    }
}
