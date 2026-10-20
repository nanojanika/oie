package ee.nano.data.local

import android.app.Application
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.mergeMedicationLayers
import ee.nano.testsupport.RobolectricSdk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class MedicationDaoAdoptionTest {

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

    private fun custom(id: Long, name: String, targetUid: String? = null) =
        MedicationRecord(id = id, name = name, isCustom = true, targetUid = targetUid, createdAt = 0)

    private fun course(id: Long, medicationId: Long, start: String = "2026-06-01", remoteId: Long? = null, targetUid: String? = null) =
        MedicationEntry(id = id, medicationId = medicationId, startDate = start, remoteId = remoteId, targetUid = targetUid, createdAt = 0)

    @Test
    fun `a course whose record is not here is adopted after its record is inserted`() = runBlocking {
        val medicationId = dao.adoptMedicationRecord(custom(7_000_001, "Vanema rohi"), targetUid = "child")
        val adopted = dao.insertMedicationEntryWithFreshId(course(0, medicationId, remoteId = 900, targetUid = "child"))

        assertEquals(7_000_001L, medicationId)
        assertEquals("child", dao.getMedicationRecord(medicationId)?.targetUid)
        assertEquals(adopted, dao.getMedicationEntryByRemoteIdAndTarget(900, "child"))
        assertEquals(medicationId, adopted.medicationId)
    }

    @Test
    fun `a same-named record of the same person is reused and one of another person is not`() = runBlocking {
        dao.insertMedication(custom(100, "Nasonex"))

        assertEquals(100L, dao.adoptMedicationRecord(custom(200, "Nasonex"), targetUid = null))
        assertEquals(300L, dao.adoptMedicationRecord(custom(300, "Nasonex"), targetUid = "child"))
        assertEquals(listOf(100L, 300L), dao.getAllMedicationsUnfilteredOnce().map { it.id }.sorted())
    }

    @Test
    fun `a record already here by id is kept as it is`() = runBlocking {
        dao.insertMedication(custom(100, "Nasonex"))
        dao.insertMedicationEntry(course(1, 100))

        assertEquals(100L, dao.adoptMedicationRecord(custom(100, "Renamed elsewhere"), targetUid = null))
        assertEquals("Nasonex", dao.getMedicationRecord(100)?.name)
        assertEquals(1, dao.getAllMedicationEntriesOwn().size)
    }

    @Test
    fun `an explicit id already in use neither replaces the row nor throws`() = runBlocking {
        dao.insertMedication(custom(100, "Nasonex"))
        dao.insertMedicationEntry(course(1, 100))

        assertEquals(-1L, dao.insertMedication(custom(100, "Other")))
        assertEquals(-1L, dao.insertMedicationEntry(course(1, 100, start = "2026-07-01")))

        assertEquals("Nasonex", dao.getMedicationRecord(100)?.name)
        assertEquals("2026-06-01", dao.getMedicationEntry(1)?.startDate)
    }

    @Test
    fun `a taken explicit id is re-minted by the fresh-id inserts`() = runBlocking {
        dao.insertMedication(custom(100, "Nasonex"))
        dao.insertMedicationEntry(course(1, 100))

        val record = dao.insertMedicationWithFreshId(custom(100, "Zyrtec"))
        val entry = dao.insertMedicationEntryWithFreshId(course(1, record.id, start = "2026-07-01"))

        assertNotEquals(100L, record.id)
        assertEquals("Zyrtec", dao.getMedicationRecord(record.id)?.name)
        assertNotEquals(1L, entry.id)
        assertEquals("2026-07-01", dao.getMedicationEntry(entry.id)?.startDate)
        assertEquals("2026-06-01", dao.getMedicationEntry(1)?.startDate)
    }

    @Test
    fun `the shared course adoption inserts the record first, then updates the same course by remote id`() = runBlocking {
        val record = custom(7_000_001, "Vanema rohi")
        val first = dao.adoptMedicationEntry(course(900, 7_000_001, targetUid = "remote"), record, targetUid = "child")!!
        val again = dao.adoptMedicationEntry(course(900, 7_000_001, start = "2026-06-02"), record, targetUid = "child")!!

        assertEquals(true, first.inserted)
        assertEquals(900L, first.entry.remoteId)
        assertEquals("child", first.entry.targetUid)
        assertEquals(false, again.inserted)
        assertEquals(first.entry.id, again.entry.id)
        assertEquals(listOf("2026-06-02"), dao.getAllMedicationEntriesTarget("child").map { it.startDate })
    }

    @Test
    fun `a course edited here and not yet sent keeps its edit over an older synced copy`() = runBlocking {
        val medicationId = dao.adoptMedicationRecord(custom(7_000_001, "Vanema rohi"), targetUid = null)
        dao.insertMedicationEntryWithFreshId(
            course(5, medicationId, remoteId = 900).copy(notes = "here", syncState = SyncState.PENDING, updatedAt = 2_000)
        )

        dao.adoptMedicationEntry(course(900, medicationId).copy(notes = "synced", updatedAt = 1_000), record = null, targetUid = null)
        assertEquals("here", dao.getMedicationEntry(5)!!.notes)

        dao.adoptMedicationEntry(course(900, medicationId).copy(notes = "newer", updatedAt = 3_000), record = null, targetUid = null)
        assertEquals("a newer synced copy still wins", "newer", dao.getMedicationEntry(5)!!.notes)
        assertEquals(SyncState.SYNCED, dao.getMedicationEntry(5)!!.syncState)
    }

    @Test
    fun `a course of an unknown medication without its record is not adopted`() = runBlocking {
        assertEquals(null, dao.adoptMedicationEntry(course(900, 555), record = null, targetUid = null))
        assertEquals(emptyList<MedicationEntry>(), dao.getAllMedicationEntriesOwn())
    }

    @Test
    fun `a local course with the same medication and start keeps its own remote identity`() = runBlocking {
        dao.insertMedication(custom(100, "Nasonex"))
        dao.insertMedicationEntry(course(1, 100))

        val adopted = dao.adoptMedicationEntry(course(900, 200), custom(200, "Nasonex"), targetUid = null)!!

        assertEquals(1L, adopted.entry.id)
        assertEquals(null, adopted.entry.remoteId)
        assertEquals(1, dao.getAllMedicationEntriesOwn().size)
    }

    @Test
    fun `another person's custom record with the same id is not reused and a built-in is shared`() = runBlocking {
        dao.insertMedication(custom(100, "Nasonex", targetUid = "child"))
        dao.insertMedication(MedicationRecord(id = 5, name = "Zyrtec", createdAt = 0))

        val own = dao.adoptMedicationRecord(custom(100, "Nasonex"), targetUid = null)
        assertNotEquals(100L, own)
        assertEquals(null, dao.getMedicationRecord(own)?.targetUid)
        assertEquals(5L, dao.adoptMedicationRecord(MedicationRecord(id = 50, name = "Zyrtec", createdAt = 0), targetUid = "child"))
    }

    @Test
    fun `two devices with a same-named medication show one record with both courses`() = runBlocking {
        dao.insertMedication(custom(100, "Nasonex"))
        dao.insertMedicationEntry(course(1, 100))
        val remote = MedicationLayer(listOf(course(2, 200, start = "2026-06-10")), listOf(custom(200, "Nasonex")))

        val shown = mergeMedicationLayers(
            MedicationLayer(dao.getAllMedicationEntriesOwn(), dao.getAllMedicationsOnce(null)),
            remote
        )
        assertEquals(listOf("Nasonex"), shown.records.map { it.name })
        assertEquals(listOf(100L, 100L), shown.entries.map { it.medicationId })

        val medicationId = dao.adoptMedicationRecord(custom(200, "Nasonex"), targetUid = null)
        dao.insertMedicationEntryWithFreshId(course(0, medicationId, start = "2026-06-10", remoteId = 2))
        assertEquals(listOf(100L), dao.getAllMedicationsUnfilteredOnce().map { it.id })

        val afterAdoption = mergeMedicationLayers(
            MedicationLayer(dao.getAllMedicationEntriesOwn(), dao.getAllMedicationsOnce(null)),
            remote
        )
        assertEquals(2, afterAdoption.entries.size)
    }
}
