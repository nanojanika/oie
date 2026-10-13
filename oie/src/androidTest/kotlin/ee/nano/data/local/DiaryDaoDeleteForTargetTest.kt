package ee.nano.data.local

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DiaryDaoDeleteForTargetTest {

    private lateinit var db: DiaryDatabase
    private lateinit var dao: DiaryDao

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, DiaryDatabase::class.java)
            .setDriver(AndroidSQLiteDriver())
            .allowMainThreadQueries()
            .build()
        dao = db.diaryDao()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun deleteAllForTarget_removesOnlyThatPersonsRows() = runBlocking {
        listOf(DEP, null).forEach { seed(it) }

        dao.deleteAllForTarget(DEP)

        assertEquals(0, dao.getEntryCount(DEP))
        assertEquals(0, dao.getQuickMarkCount(DEP))
        assertEquals(0, dao.getSymptomMarkCount(DEP))
        assertEquals(0, dao.getAllMedicationEntriesTarget(DEP).size)
        assertEquals(0, dao.getMedicationTakenLogsForDate(DATE, DEP).size)
        assertEquals(0, dao.getAllMedicationsUnfilteredOnce().count { it.targetUid == DEP })

        assertEquals(1, dao.getEntryCount(null))
        assertEquals(1, dao.getQuickMarkCount(null))
        assertEquals(1, dao.getSymptomMarkCount(null))
        assertEquals(1, dao.getAllMedicationEntriesOwn().size)
        assertEquals(1, dao.getMedicationTakenLogsForDate(DATE, null).size)
    }

    private suspend fun seed(target: String?) {
        dao.insertEntry(DiaryEntry(date = DATE, targetUid = target))
        dao.insertQuickMark(QuickMark(date = DATE, icon = "🤧", targetUid = target))
        dao.insertSymptomMark(SymptomMark(date = DATE, targetUid = target))
        val recordId = dao.insertMedication(MedicationRecord(name = "Med-$target", isCustom = true, targetUid = target))
        val medEntryId = dao.insertMedicationEntry(MedicationEntry(medicationId = recordId, startDate = DATE, targetUid = target))
        dao.insertMedicationTakenLog(MedicationTakenLog(medicationEntryId = medEntryId, date = DATE))
    }

    private companion object {
        const val DEP = "dep1"
        const val DATE = "2026-09-01"
    }
}
