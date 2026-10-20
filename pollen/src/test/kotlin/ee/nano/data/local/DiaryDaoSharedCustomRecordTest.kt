package ee.nano.data.local

import android.app.Application
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.testsupport.RobolectricSdk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class DiaryDaoSharedCustomRecordTest {

    private lateinit var db: DiaryDatabase
    private lateinit var dao: DiaryDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java)
            .setDriver(AndroidSQLiteDriver())
            .allowMainThreadQueries()
            .build()
        dao = db.diaryDao()
    }

    @After
    fun tearDown() = db.close()

    private fun custom(id: Long, targetUid: String?) =
        MedicationRecord(id = id, name = "Rohi $id", isCustom = true, targetUid = targetUid, createdAt = 0)

    private fun course(id: Long, medicationId: Long, targetUid: String?, createdAt: Long = 0) =
        MedicationEntry(id = id, medicationId = medicationId, startDate = "2026-06-01", targetUid = targetUid, createdAt = createdAt)

    @Test
    fun `a custom record another person still uses is handed to them and their course stays`() = runBlocking {
        dao.insertMedication(custom(100, DEP))
        dao.insertMedicationEntry(course(1, 100, DEP))
        dao.insertMedicationEntry(course(2, 100, null))
        dao.insertMedicationEntry(course(3, 100, "child"))

        dao.deleteAllForTarget(DEP)

        assertNull(dao.getMedicationRecord(100)!!.targetUid)
        assertEquals(listOf(2L), dao.getAllMedicationEntriesOwn().map { it.id })
        assertEquals(listOf(3L), dao.getAllMedicationEntriesTarget("child").map { it.id })
        assertEquals(0, dao.getAllMedicationEntriesTarget(DEP).size)
    }

    @Test
    fun `a shared custom record goes to the person of the oldest course, not of the lowest id`() = runBlocking {
        dao.insertMedication(custom(100, DEP))
        dao.insertMedicationEntry(course(1, 100, DEP))
        dao.insertMedicationEntry(course(5, 100, null, createdAt = 2_000))
        dao.insertMedicationEntry(course(9, 100, "child", createdAt = 1_000))

        dao.deleteAllForTarget(DEP)

        assertEquals("child", dao.getMedicationRecord(100)!!.targetUid)
        assertEquals(listOf(5L), dao.getAllMedicationEntriesOwn().map { it.id })
        assertEquals(listOf(9L), dao.getAllMedicationEntriesTarget("child").map { it.id })
    }

    @Test
    fun `a record used only by the removed person or by nobody is deleted`() = runBlocking {
        dao.insertMedication(custom(100, DEP))
        dao.insertMedication(custom(101, DEP))
        dao.insertMedicationEntry(course(1, 100, DEP))

        dao.deleteAllForTarget(DEP)

        assertNull(dao.getMedicationRecord(100))
        assertNull(dao.getMedicationRecord(101))
    }

    @Test
    fun `another person's custom records are untouched`() = runBlocking {
        dao.insertMedication(custom(200, "child"))
        dao.insertMedicationEntry(course(1, 200, "child"))

        dao.deleteAllForTarget(DEP)

        assertEquals("child", dao.getMedicationRecord(200)!!.targetUid)
        assertEquals(1, dao.getAllMedicationEntriesTarget("child").size)
    }

    private companion object {
        const val DEP = "dep1"
    }
}
