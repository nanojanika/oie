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
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SentRecord
import ee.nano.domain.model.ServerCopy
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.SyncState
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
@Config(application = Application::class, sdk = [34])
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
    fun `an unlinked child's remaining rows leave the queue`() = runBlocking {
        dayMarks.insertSymptomMark(SymptomMark(id = 7, date = DAY, targetUid = "kid"))
        dayMarks.insertQuickMark(QuickMark(id = 8, date = DAY, icon = "🤧", targetUid = "kid"))
        diaryEntries.insertEntry(DiaryEntry(id = 9, date = DAY, targetUid = "kid"))
        medications.insertMedicationWithFreshId(MedicationRecord(id = 10, name = "Lapse", isCustom = true, targetUid = "kid"))
        dayMarks.insertSymptomMark(SymptomMark(id = 11, date = DAY))

        dao.deleteUnlinkedChildData("kid")

        assertEquals(listOf(11L), outbox.getPendingRows().map { it.id })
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

    private companion object {
        const val DAY = "2026-06-15"
    }
}
