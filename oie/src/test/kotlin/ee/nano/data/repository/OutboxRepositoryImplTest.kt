package ee.nano.data.repository

import android.app.Application
import ee.nano.data.repository.contract.InMemoryDiaryDatabase
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.OutboxRow
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SentRecord
import ee.nano.domain.model.ServerCopy
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.sync.SyncedCollection
import ee.nano.testsupport.RobolectricSdk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class OutboxRepositoryImplTest {

    @get:Rule
    val database = InMemoryDiaryDatabase()

    private var clock = 1_000L
    private val stamp = MonotonicRowStamp { clock }
    private val dao get() = database.dao
    private val diaryEntries by lazy { DiaryEntryRepositoryImpl(dao, stamp) }
    private val dayMarks by lazy { DayMarkRepositoryImpl(dao, stamp) }
    private val medications by lazy { MedicationRepositoryImpl(dao, stamp) }
    private val outbox by lazy { OutboxRepositoryImpl(dao) }

    @Test
    fun `each write takes a stamp after the last one, even when the clock has not moved`() {
        clock = 5_000L
        assertEquals(listOf(5_000L, 5_001L, 5_002L), List(3) { stamp.next() })
        clock = 9_000L
        assertEquals(9_000L, stamp.next())
        clock = 1L
        assertEquals("a clock set back never repeats a stamp", 9_001L, stamp.next())
    }

    @Test
    fun `inserts and updates of every uploaded table queue the row, a status sweep and an adoption do not`() = runBlocking {
        val markId = dayMarks.insertQuickMark(QuickMark(date = DAY, icon = "🤧", createdAt = 1))
        dayMarks.insertSymptomMark(SymptomMark(id = 7, date = DAY))
        val record = medications.insertMedicationWithFreshId(MedicationRecord(id = 40, name = "Oma", isCustom = true))
        val course = medications.insertMedicationEntryWithFreshId(MedicationEntry(id = 50, medicationId = 40, startDate = DAY))
        medications.insertMedicationTakenLog(MedicationTakenLog(id = 60, medicationEntryId = 50, date = DAY))
        diaryEntries.insertEntry(DiaryEntry(id = 70, date = DAY))

        assertEquals(
            listOf("Record" to 40L, "Course" to 50L, "Taken" to 60L, "Diary" to 70L, "Quick" to markId, "Symptom" to 7L),
            outbox.getPendingRows().map { it.javaClass.simpleName to it.id }
        )
        assertEquals("a taken log carries its course", course.id, (outbox.getPendingRows()[2] as OutboxRow.Taken).course.id)
        outbox.getPendingRows().forEach { assertTrue(outbox.markSynced(it)) }

        medications.updateMedicationStatus(50, MedicationStatus.COMPLETED)
        medications.adoptMedicationEntry(
            MedicationEntry(id = 90, medicationId = 40, startDate = "2026-06-20", remoteId = 90),
            record.copy(syncState = SyncState.SYNCED), targetUid = null
        )
        assertEquals(emptyList<OutboxRow>(), outbox.getPendingRows())

        medications.updateMedicationEntry(course.copy(notes = "õhtul", syncState = SyncState.SYNCED))
        assertEquals(listOf("Course" to 50L), outbox.getPendingRows().map { it.javaClass.simpleName to it.id })
    }

    @Test
    fun `a symptom or allergen change queues its entry, whose upload carries them`() = runBlocking {
        dao.insertSymptom(SymptomRecord(id = 3, nameEt = "Nohu", icon = "🤧"))
        val id = diaryEntries.insertEntry(DiaryEntry(id = 70, date = DAY))
        outbox.getPendingRows().forEach { outbox.markSynced(it) }

        listOf<suspend () -> Unit>(
            { diaryEntries.insertDiarySymptom(DiarySymptom(id, 3, severity = null)) },
            { diaryEntries.deleteDiarySymptom(id, 3) },
            { diaryEntries.insertAllergen(AllergenEntry(diaryEntryId = id, name = "Kask", category = ee.nano.domain.enum.AllergenCategory.FOOD, severity = 2)) },
            { diaryEntries.deleteAllergensByEntry(id) },
            { diaryEntries.deleteDiarySymptomsByEntry(id) },
        ).forEach { write ->
            write()
            val row = outbox.getPendingRows().single() as OutboxRow.Diary
            assertEquals(id, row.id)
            assertTrue(outbox.markSynced(row))
        }
    }

    @Test
    fun `mark-synced misses a row written again since it was read, and a row that is gone`() = runBlocking {
        dayMarks.insertSymptomMark(SymptomMark(id = 7, date = DAY, notes = "a"))
        val read = outbox.getPendingRows().single()

        dayMarks.updateSymptomMark(dao.getSymptomMarkById(7)!!.copy(notes = "b"))
        assertFalse(outbox.markSynced(read))
        assertEquals(SyncState.PENDING, dao.getSymptomMarkById(7)!!.syncState)

        val fresh = outbox.getPendingRows().single()
        dayMarks.deleteSymptomMark(dao.getSymptomMarkById(7)!!)
        assertFalse(outbox.markSynced(fresh))
    }

    @Test
    fun `an accepted upload confirms its row only while the row still holds what was sent`() = runBlocking {
        val markId = dayMarks.insertQuickMark(QuickMark(id = 11, date = DAY, icon = "🤧", createdAt = 1))
        val sent = dao.getQuickMarkById(markId)!!.copy(updatedAt = 99_999)
        dayMarks.updateQuickMark(dao.getQuickMarkById(markId)!!.copy(icon = "🌈"))

        assertFalse("the row changed after the send", outbox.confirmSent(SentRecord.Quick(sent)))
        assertTrue(outbox.confirmSent(SentRecord.Quick(sent.copy(icon = "🌈"))))
        assertEquals(SyncState.SYNCED, dao.getQuickMarkById(markId)!!.syncState)
        assertFalse("a synced-only record has no row", outbox.confirmSent(SentRecord.Symptom(SymptomMark(id = 404, date = DAY))))
    }

    @Test
    fun `an accepted course upload leaves its row with the stamp it was sent with, the server copy's`() = runBlocking {
        medications.insertMedicationWithFreshId(MedicationRecord(id = 40, name = "Oma", isCustom = true))
        val course = medications.insertMedicationEntryWithFreshId(MedicationEntry(id = 50, medicationId = 40, startDate = DAY))
        val sent = dao.getMedicationEntry(course.id)!!.copy(updatedAt = 99_999)

        assertTrue(outbox.confirmSent(SentRecord.Course(sent)))

        val stored = dao.getMedicationEntry(course.id)!!
        assertEquals(SyncState.SYNCED to 99_999L, stored.syncState to stored.updatedAt)
        assertFalse("confirmed once", outbox.confirmSent(SentRecord.Course(sent)))
    }

    @Test
    fun `a diary entry is confirmed with its own symptoms and allergens, and a taken fact by its course and date`() = runBlocking {
        dao.insertSymptom(SymptomRecord(id = 3, nameEt = "Nohu", icon = "🤧"))
        val id = diaryEntries.insertEntry(DiaryEntry(id = 70, date = DAY))
        diaryEntries.insertDiarySymptom(DiarySymptom(id, 3, severity = 2))
        val entry = dao.getEntryById(id)!!

        assertFalse(outbox.confirmSent(SentRecord.Diary(entry, emptyList(), emptyList())))
        assertTrue(outbox.confirmSent(SentRecord.Diary(entry, listOf(DiarySymptom(id, 3, severity = 2)), emptyList())))

        medications.insertMedicationWithFreshId(MedicationRecord(id = 40, name = "Oma", isCustom = true))
        medications.insertMedicationEntryWithFreshId(MedicationEntry(id = 50, medicationId = 40, startDate = DAY, remoteId = 77))
        medications.insertMedicationTakenLog(MedicationTakenLog(id = 60, medicationEntryId = 50, date = DAY))
        assertFalse(outbox.confirmSent(SentRecord.TakenFact(50, DAY)))
        assertTrue("the fact is keyed by the canonical (remote) id", outbox.confirmSent(SentRecord.TakenFact(77, DAY)))
        assertEquals(SyncState.SYNCED, dao.getMedicationTakenLogById(60)!!.syncState)
    }

    @Test
    fun `isUnchanged is false once the row is written again or deleted`() = runBlocking {
        dayMarks.insertSymptomMark(SymptomMark(id = 7, date = DAY))
        val read = outbox.getPendingRows().single()
        assertTrue(outbox.isUnchanged(read))
        dayMarks.updateSymptomMark(dao.getSymptomMarkById(7)!!.copy(notes = "b"))
        assertFalse(outbox.isUnchanged(read))
        val fresh = outbox.getPendingRows().single()
        dayMarks.deleteSymptomMark(dao.getSymptomMarkById(7)!!)
        assertFalse(outbox.isUnchanged(fresh))
    }

    @Test
    fun `an unlinked child's rows are deleted, not sent`() = runBlocking {
        dayMarks.insertSymptomMark(SymptomMark(id = 7, date = DAY, targetUid = "kid"))
        dayMarks.insertQuickMark(QuickMark(id = 8, date = DAY, icon = "🤧", targetUid = "kid"))
        diaryEntries.insertEntry(DiaryEntry(id = 9, date = DAY, targetUid = "kid"))
        medications.insertMedicationWithFreshId(MedicationRecord(id = 10, name = "Lapse", isCustom = true, targetUid = "kid"))
        dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY))

        dao.deleteUnlinkedChildData("kid")

        assertEquals(listOf(11L), outbox.getPendingRows().map { it.id })
        assertEquals(emptyList<String>(), dao.getRowTargets())
    }

    @Test
    fun `a server copy replaces no row written again or gone, and a copy of another kind only marks the row synced`() = runBlocking {
        dayMarks.insertQuickMark(QuickMark(id = 11, date = DAY, icon = "🤧", createdAt = 1))
        dayMarks.insertSymptomMark(SymptomMark(id = 7, date = DAY))
        medications.insertMedicationWithFreshId(MedicationRecord(id = 40, name = "Oma", isCustom = true))
        medications.insertMedicationEntryWithFreshId(MedicationEntry(id = 50, medicationId = 40, startDate = DAY))
        medications.insertMedicationTakenLog(MedicationTakenLog(id = 60, medicationEntryId = 50, date = DAY))
        diaryEntries.insertEntry(DiaryEntry(id = 70, date = DAY))
        val read = outbox.getPendingRows()
        clock = 9_000L
        dayMarks.updateSymptomMark(dao.getSymptomMarkById(7)!!.copy(notes = "siin"))
        medications.updateMedicationEntry(dao.getMedicationEntry(50)!!.copy(notes = "siin"))
        diaryEntries.updateEntry(dao.getEntryById(70)!!.copy(notes = "siin"))
        dao.deleteMedicationTakenLog(dao.getMedicationTakenLogById(60)!!)
        val server = 5_000L
        val copies = mapOf(
            "Record" to ServerCopy.Diary(DiaryEntryWithDetails(DiaryEntry(id = 40, date = DAY, updatedAt = server), emptyList(), emptyList())),
            "Course" to ServerCopy.Course(MedicationEntry(id = 50, medicationId = 1, startDate = DAY, notes = "server", updatedAt = server)),
            "Taken" to ServerCopy.Taken(MedicationTakenLog(id = 1, medicationEntryId = 1, date = DAY, takenAt = 3, updatedAt = server)),
            "Diary" to ServerCopy.Diary(DiaryEntryWithDetails(DiaryEntry(id = 70, date = DAY, notes = "server", updatedAt = server), emptyList(), emptyList())),
            "Quick" to ServerCopy.Unreadable(server),
            "Symptom" to ServerCopy.Symptom(SymptomMark(id = 7, date = DAY, notes = "server", updatedAt = server))
        )

        val adopted = read.associate { it.javaClass.simpleName to outbox.adoptServerCopy(it, copies.getValue(it.javaClass.simpleName)) }

        assertEquals(
            mapOf("Record" to true, "Course" to false, "Taken" to false, "Diary" to false, "Quick" to true, "Symptom" to false),
            adopted
        )
        assertEquals("a copy of another kind leaves the content", "Oma", dao.getMedicationRecord(40)!!.name)
        assertEquals(SyncState.SYNCED, dao.getMedicationRecord(40)!!.syncState)
        assertEquals("🤧" to SyncState.SYNCED, dao.getQuickMarkById(11)!!.let { it.icon to it.syncState })
        assertEquals(listOf("siin", "siin", "siin"), listOf(dao.getSymptomMarkById(7)!!.notes, dao.getMedicationEntry(50)!!.notes, dao.getEntryById(70)!!.notes))
        assertEquals(null, dao.getMedicationTakenLogById(60))
        assertEquals(
            "the rows written again stay queued",
            listOf("Course" to 50L, "Diary" to 70L, "Symptom" to 7L),
            outbox.getPendingRows().map { it.javaClass.simpleName to it.id }
        )
    }

    @Test
    fun `a re-queue takes one person's synced rows into the queue under their stamps, and leaves predefined records`() = runBlocking {
        writeRowsFor(null, base = 100)
        writeRowsFor("dep", base = 200)
        writeRowsFor("kid", base = 300)
        dao.insertMedication(MedicationRecord(id = 1_000, name = "Predefined", isCustom = false, updatedAt = 5))
        outbox.getPendingRows().forEach { assertTrue(outbox.markSynced(it)) }
        val stampsBefore = listOf(dao.getEntryById(170)!!.updatedAt, dao.getMedicationTakenLogById(160)!!.updatedAt)

        outbox.requeueSyncedRows(null)
        outbox.requeueSyncedRows("dep")

        assertEquals(
            listOf(
                "Record" to 140L, "Record" to 240L, "Course" to 150L, "Course" to 250L, "Taken" to 160L, "Taken" to 260L,
                "Diary" to 170L, "Diary" to 270L, "Quick" to 110L, "Quick" to 210L, "Symptom" to 107L, "Symptom" to 207L,
            ),
            outbox.getPendingRows().map { it.javaClass.simpleName to it.id }.sortedWith(compareBy({ KINDS.indexOf(it.first) }, { it.second }))
        )
        assertEquals("a re-queue keeps the edit time", stampsBefore, listOf(dao.getEntryById(170)!!.updatedAt, dao.getMedicationTakenLogById(160)!!.updatedAt))
        assertEquals(SyncState.SYNCED, dao.getMedicationRecord(1_000)!!.syncState)
        assertEquals(SyncState.SYNCED, dao.getEntryById(370)!!.syncState)

        outbox.requeueSyncedRows(null)
        assertEquals("a second re-queue changes nothing", 12, outbox.getPendingRows().size)
    }

    @Test
    fun `a deletion's documents queue the synced rows that are their records, per person, and answer which are pending`() = runBlocking {
        writeRowsFor(null, base = 100)
        writeRowsFor("dep", base = 200)
        dao.insertMedication(MedicationRecord(id = 1_000, name = "Predefined", isCustom = false, updatedAt = 5))
        outbox.getPendingRows().forEach { assertTrue(outbox.markSynced(it)) }
        medications.adoptMedicationEntry(
            MedicationEntry(id = 0, medicationId = 140, startDate = "2026-06-20", remoteId = 900),
            dao.getMedicationRecord(140)!!, targetUid = null
        )
        val stamp = dao.getEntryById(170)!!.updatedAt
        val adoptedRowId = dao.getMedicationEntryByRemoteId(900)!!.id

        assertEquals(setOf(107L), outbox.requeueSyncedRecords(null, SyncedCollection.SYMPTOM_MARKS, setOf(107L, 207L, 999L)))
        assertEquals(setOf(110L), outbox.requeueSyncedRecords(null, SyncedCollection.QUICK_MARKS, setOf(110L)))
        assertEquals(setOf(170L), outbox.requeueSyncedRecords(null, SyncedCollection.DIARY_ENTRIES, setOf(170L)))
        assertEquals(setOf(150L, 900L), outbox.requeueSyncedRecords(null, SyncedCollection.MEDICATION_ENTRIES, setOf(150L, 900L, adoptedRowId)))
        val fact = medicationTakenFactId(150L, DAY)
        assertEquals(setOf(fact), outbox.requeueSyncedRecords(null, SyncedCollection.MEDICATION_TAKEN_LOGS, setOf(fact, 260L)))
        assertEquals(setOf(240L), outbox.requeueSyncedRecords("dep", SyncedCollection.MEDICATION_RECORDS, setOf(240L, 1_000L)))

        assertEquals(
            listOf("Record" to 240L, "Course" to 150L, "Course" to 900L, "Taken" to 160L, "Diary" to 170L, "Quick" to 110L, "Symptom" to 107L),
            outbox.getPendingRows().map { it.javaClass.simpleName to ((it as? OutboxRow.Course)?.entry?.let { e -> e.remoteId ?: e.id } ?: it.id) }
                .sortedWith(compareBy({ KINDS.indexOf(it.first) }, { it.second }))
        )
        assertEquals("a re-queue keeps the edit time", stamp, dao.getEntryById(170)!!.updatedAt)
        assertEquals("another person's row under the same id stays", SyncState.SYNCED, dao.getSymptomMarkById(207)!!.syncState)
        assertEquals("a predefined record stays", SyncState.SYNCED, dao.getMedicationRecord(1_000)!!.syncState)
        assertEquals("no Room check after a restart compares the queued course", emptyList<Any>(), dao.syncedAdoptedOwnCourses())
        assertEquals("a row already pending counts", setOf(107L), outbox.requeueSyncedRecords(null, SyncedCollection.SYMPTOM_MARKS, setOf(107L)))
        assertEquals(emptySet<Long>(), outbox.requeueSyncedRecords(null, SyncedCollection.SYMPTOM_MARKS, emptySet()))
    }

    @Test
    fun `the row targets are every person a row or a queued cleanup names, never the owner`() = runBlocking {
        writeRowsFor(null, base = 100)
        writeRowsFor("dep", base = 200)
        dao.insertMedication(MedicationRecord(id = 900, name = "Only a record", isCustom = true, targetUid = "rec-only"))
        dao.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DELETE_QUICK_MARK, loserId = 1, survivorId = 2, targetUid = "gone-kid"))
        dao.insertPendingRemoteCleanup(PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_RECONCILE_SELF_MARKS, loserId = 0, survivorId = 0))

        assertEquals(setOf("dep", "rec-only", "gone-kid"), outbox.rowTargets())
    }

    private suspend fun writeRowsFor(target: String?, base: Long) {
        dayMarks.insertQuickMark(QuickMark(id = base + 10, date = DAY, icon = "🤧", createdAt = 1, targetUid = target))
        dayMarks.insertSymptomMark(SymptomMark(id = base + 7, date = DAY, targetUid = target))
        medications.insertMedicationWithFreshId(MedicationRecord(id = base + 40, name = "Oma $base", isCustom = true, targetUid = target))
        medications.insertMedicationEntryWithFreshId(MedicationEntry(id = base + 50, medicationId = base + 40, startDate = DAY, targetUid = target))
        medications.insertMedicationTakenLog(MedicationTakenLog(id = base + 60, medicationEntryId = base + 50, date = DAY))
        diaryEntries.insertEntry(DiaryEntry(id = base + 70, date = DAY, targetUid = target))
    }

    private companion object {
        const val DAY = "2026-06-15"
        val KINDS = listOf("Record", "Course", "Taken", "Diary", "Quick", "Symptom")
    }
}
