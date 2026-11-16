package ee.nano.data.local

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.mergeMedicationLayers
import ee.nano.testsupport.PlatformDatabaseTest
import ee.nano.testsupport.testDatabaseBuilder
import ee.nano.testsupport.testDatabasePath
import ee.nano.testsupport.testDriver
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class MedicationDaoAdoptionTest : PlatformDatabaseTest() {

    private lateinit var db: DiaryDatabase
    private lateinit var dao: DiaryDao

    @BeforeTest
    fun setUp() {
        testDatabasePath(DB_NAME)
        db = testDatabaseBuilder(DB_NAME)
            .setDriver(testDriver())
            .build()
        dao = db.diaryDao()
    }

    @AfterTest
    fun tearDown() = db.close()

    private fun custom(id: Long, name: String, targetUid: String? = null) =
        MedicationRecord(id = id, name = name, isCustom = true, targetUid = targetUid, createdAt = 0)

    private fun course(id: Long, medicationId: Long, start: String = "2026-06-01", remoteId: Long? = null, targetUid: String? = null) =
        MedicationEntry(id = id, medicationId = medicationId, startDate = start, remoteId = remoteId, targetUid = targetUid, createdAt = 0)

    @Test
    fun `a course whose record is not here is adopted after its record is inserted`() = runTest {
        val medicationId = dao.adoptMedicationRecord(custom(7_000_001, "Vanema rohi"), targetUid = "child")
        val adopted = dao.insertMedicationEntryWithFreshId(course(0, medicationId, remoteId = 900, targetUid = "child"))

        assertEquals(7_000_001L, medicationId)
        assertEquals("child", dao.getMedicationRecord(medicationId)?.targetUid)
        assertEquals(adopted, dao.getMedicationEntryByRemoteIdAndTarget(900, "child"))
        assertEquals(medicationId, adopted.medicationId)
    }

    @Test
    fun `a same-named record of the same person is reused and one of another person is not`() = runTest {
        dao.insertMedication(custom(100, "Nasonex"))

        assertEquals(100L, dao.adoptMedicationRecord(custom(200, "Nasonex"), targetUid = null))
        assertEquals(300L, dao.adoptMedicationRecord(custom(300, "Nasonex"), targetUid = "child"))
        assertEquals(listOf(100L, 300L), dao.getAllMedicationsUnfilteredOnce().map { it.id }.sorted())
    }

    @Test
    fun `a record already here by id is kept as it is`() = runTest {
        dao.insertMedication(custom(100, "Nasonex"))
        dao.insertMedicationEntry(course(1, 100))

        assertEquals(100L, dao.adoptMedicationRecord(custom(100, "Renamed elsewhere"), targetUid = null))
        assertEquals("Nasonex", dao.getMedicationRecord(100)?.name)
        assertEquals(1, dao.getAllMedicationEntriesOwn().size)
    }

    @Test
    fun `an explicit id already in use neither replaces the row nor throws`() = runTest {
        dao.insertMedication(custom(100, "Nasonex"))
        dao.insertMedicationEntry(course(1, 100))

        assertEquals(-1L, dao.insertMedication(custom(100, "Other")))
        assertEquals(-1L, dao.insertMedicationEntry(course(1, 100, start = "2026-07-01")))

        assertEquals("Nasonex", dao.getMedicationRecord(100)?.name)
        assertEquals("2026-06-01", dao.getMedicationEntry(1)?.startDate)
    }

    @Test
    fun `a taken explicit id is re-minted by the fresh-id inserts`() = runTest {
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
    fun `the shared course adoption inserts the record first - then updates the same course by remote id`() = runTest {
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
    fun `a course edited here and not yet sent keeps its edit over an older synced copy`() = runTest {
        val medicationId = dao.adoptMedicationRecord(custom(7_000_001, "Vanema rohi"), targetUid = null)
        dao.insertMedicationEntryWithFreshId(
            course(5, medicationId, remoteId = 900).copy(notes = "here", syncState = SyncState.PENDING, updatedAt = 2_000)
        )

        dao.adoptMedicationEntry(course(900, medicationId).copy(notes = "synced", updatedAt = 1_000), record = null, targetUid = null)
        assertEquals("here", dao.getMedicationEntry(5)!!.notes)

        dao.adoptMedicationEntry(course(900, medicationId).copy(notes = "newer", updatedAt = 3_000), record = null, targetUid = null)
        assertEquals("newer", dao.getMedicationEntry(5)!!.notes, "a newer synced copy still wins")
        assertEquals(SyncState.SYNCED, dao.getMedicationEntry(5)!!.syncState)
    }

    @Test
    fun `a course of an unknown medication without its record is not adopted`() = runTest {
        assertEquals(null, dao.adoptMedicationEntry(course(900, 555), record = null, targetUid = null))
        assertEquals(emptyList<MedicationEntry>(), dao.getAllMedicationEntriesOwn())
    }

    @Test
    fun `a local course with the same medication and start keeps its own remote identity`() = runTest {
        dao.insertMedication(custom(100, "Nasonex"))
        dao.insertMedicationEntry(course(1, 100))

        val adopted = dao.adoptMedicationEntry(course(900, 200), custom(200, "Nasonex"), targetUid = null)!!

        assertEquals(1L, adopted.entry.id)
        assertEquals(null, adopted.entry.remoteId)
        assertEquals(1, dao.getAllMedicationEntriesOwn().size)
    }

    @Test
    fun `another person's custom record with the same id is not reused and a built-in is shared`() = runTest {
        dao.insertMedication(custom(100, "Nasonex", targetUid = "child"))
        dao.insertMedication(MedicationRecord(id = 5, name = "Zyrtec", createdAt = 0))

        val own = dao.adoptMedicationRecord(custom(100, "Nasonex"), targetUid = null)
        assertNotEquals(100L, own)
        assertEquals(null, dao.getMedicationRecord(own)?.targetUid)
        assertEquals(5L, dao.adoptMedicationRecord(MedicationRecord(id = 50, name = "Zyrtec", createdAt = 0), targetUid = "child"))
    }

    @Test
    fun `two devices with a same-named medication show one record with both courses`() = runTest {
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

    private val people = listOf(null, "child", "dependent")

    private suspend fun builtIn(): Long {
        dao.insertMedication(MedicationRecord(id = 100, name = "Zyrtec", createdAt = 0))
        return 100L
    }

    private suspend fun rows(targetUid: String?) =
        if (targetUid == null) dao.getAllMedicationEntriesOwn() else dao.getAllMedicationEntriesTarget(targetUid)

    @Test
    fun `two remote courses of one medication - start day and person with different remote ids stay two local rows`() = runTest {
        val medicationId = builtIn()
        people.forEach { person ->
            dao.adoptMedicationEntry(course(900, medicationId).copy(notes = "first"), record = null, targetUid = person)
            dao.adoptMedicationEntry(course(901, medicationId).copy(notes = "second"), record = null, targetUid = person)

            val stored = rows(person)
            assertEquals(listOf(900L to "first", 901L to "second"), stored.map { it.remoteId to it.notes }.sortedBy { it.first }, "$person")
            assertEquals(2, stored.map { it.id }.distinct().size, "$person")
        }
    }

    @Test
    fun `adopting the same remote course again keeps one row under the same local id`() = runTest {
        val medicationId = builtIn()
        people.forEach { person ->
            val first = dao.adoptMedicationEntry(course(900, medicationId), record = null, targetUid = person)!!
            val again = dao.adoptMedicationEntry(course(900, medicationId).copy(notes = "later"), record = null, targetUid = person)!!

            assertEquals(false, again.inserted, "$person")
            assertEquals(listOf(first.entry.id to "later"), rows(person).map { it.id to it.notes }, "$person")
        }
    }

    @Test
    fun `a local course not yet sent is still taken as the remote course on its first adoption`() = runTest {
        val medicationId = builtIn()
        dao.insertMedicationEntry(course(1, medicationId).copy(createdAt = 5_000, syncState = SyncState.PENDING))

        val adopted = dao.adoptMedicationEntry(course(900, medicationId).copy(createdAt = 5_000), record = null, targetUid = null)!!
        dao.adoptMedicationEntry(course(900, medicationId).copy(createdAt = 5_000), record = null, targetUid = null)

        assertEquals(1L, adopted.entry.id)
        assertEquals(listOf(1L), dao.getAllMedicationEntriesOwn().map { it.id })
    }

    @Test
    fun `a local course made at another time is not taken for a remote course of the same medication and start day`() = runTest {
        val medicationId = builtIn()
        dao.insertMedicationEntry(course(1, medicationId).copy(createdAt = 1_000, notes = "here"))

        dao.adoptMedicationEntry(course(2, medicationId).copy(createdAt = 2_000, notes = "other device"), record = null, targetUid = null)

        val stored = dao.getAllMedicationEntriesOwn().sortedBy { it.createdAt }
        assertEquals(listOf("here", "other device"), stored.map { it.notes })
        assertEquals(1L, stored.first().id)
    }

    private companion object {
        const val DB_NAME = "pollen_diary_dao.db"
    }
}
