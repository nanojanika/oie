package ee.nano.domain.usecase

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SaveDiaryEntryUseCaseTest {

    private val entries = FakeDiaryEntryRepository()
    private val catalog = FakeSymptomCatalogRepository(listOf(SymptomRecord(id = 1L, nameEt = "Nohu", icon = "🤧")))
    private val cleanups = FakePendingCleanupRepository()

    private val saved = mutableListOf<Triple<DiaryEntry, List<DiarySymptom>, List<AllergenEntry>>>()
    private val created = mutableListOf<SymptomRecord>()
    private var cleanupsQueued = 0

    private fun useCase(diaryEntries: IDiaryEntryRepository = entries) = SaveDiaryEntryUseCase(diaryEntries, catalog, cleanups)

    private fun form(
        existingEntry: DiaryEntry? = null,
        notes: String = "",
        overallSeverity: Int = 5,
        symptoms: Map<Long, Int?> = emptyMap(),
        allergens: List<AllergenEntry> = emptyList(),
        stationId: Int = 23,
        targetUid: String? = null,
    ) = SaveDiaryEntryUseCase.EntryForm(DAY, existingEntry, TimeSlot.MORNING, null, overallSeverity, notes, symptoms, allergens, stationId, targetUid)

    private fun save(form: SaveDiaryEntryUseCase.EntryForm, synced: List<SymptomRecord> = emptyList(), repository: IDiaryEntryRepository = entries) =
        runBlocking {
            useCase(repository)(form, synced, { created += it }, { e, s, a -> saved += Triple(e, s, a) }, { cleanupsQueued++ })
        }

    @Test
    fun `a new entry is inserted with its symptoms and allergens and reported once`() {
        save(form(notes = "first", symptoms = mapOf(1L to 3), allergens = listOf(allergen("Kass", id = 9))))

        val stored = entries.entries.single()
        assertEquals("first", stored.notes)
        assertEquals(TimeSlot.MORNING, stored.timeSlot)
        assertEquals(23, stored.stationId)
        assertNotEquals("a new entry gets a minted id", 0L, stored.id)
        runBlocking {
            assertEquals(listOf(DiarySymptom(stored.id, 1L, 3)), entries.getDiarySymptomsForEntry(stored.id))
            assertEquals(listOf("Kass"), entries.getAllergensForEntryOnce(stored.id).map { it.name })
        }
        assertEquals(stored, saved.single().first)
        assertEquals(0L, saved.single().third.single().id)
        assertEquals(0, cleanupsQueued)
    }

    @Test
    fun `a synced-only entry keeps its id when it is first saved locally`() {
        val synced = DiaryEntry(id = 77L, date = DAY, notes = "remote")

        save(form(existingEntry = synced, notes = "edited"))

        assertEquals(77L, entries.entries.single().id)
        assertEquals("edited", entries.entries.single().notes)
        assertTrue(cleanups.cleanups.isEmpty())
    }

    @Test
    fun `an edit of the local entry rewrites it from the form and replaces its rows`() {
        val local = DiaryEntry(id = 5L, date = DAY, notes = "old", overallSeverity = 8, stationId = 1)
        runBlocking {
            entries.insertEntry(local)
            entries.insertDiarySymptom(DiarySymptom(5L, 2L, 4))
            entries.insertAllergen(allergen("Tolm", entryId = 5L))
        }

        save(form(existingEntry = local, notes = "new", overallSeverity = 2, symptoms = mapOf(1L to null), stationId = 23))

        val stored = entries.entries.single()
        assertEquals(local.copy(notes = "new", overallSeverity = 2, timeSlot = TimeSlot.MORNING, stationId = 23), stored)
        runBlocking {
            assertEquals(listOf(DiarySymptom(5L, 1L, null)), entries.getDiarySymptomsForEntry(5L))
            assertTrue(entries.getAllergensForEntryOnce(5L).isEmpty())
        }
        assertEquals(0, cleanupsQueued)
    }

    @Test
    fun `a form opened on a synced entry folds into the day's local entry and queues the synced one's cleanup`() {
        val local = DiaryEntry(id = 5L, date = DAY, notes = "local", overallSeverity = 3, timeSlot = TimeSlot.EVENING, stationId = 1)
        runBlocking {
            entries.insertEntry(local)
            entries.insertDiarySymptom(DiarySymptom(5L, 1L, 2))
        }
        val synced = DiaryEntry(id = 77L, date = DAY, notes = "remote")
        val syncedRecords = listOf(
            SymptomRecord(id = -1L, nameEt = " Nohu ", icon = "🤧"),
            SymptomRecord(id = -2L, nameEt = "Köha", icon = "😮‍💨"),
        )

        save(form(existingEntry = synced, notes = "remote\nform", overallSeverity = 6, symptoms = mapOf(-1L to 4, -2L to null)), syncedRecords)

        val cough = created.single()
        assertEquals(SymptomRecord(id = cough.id, nameEt = "Köha", icon = "😮‍💨", isCustom = true), cough)
        val stored = entries.entries.single()
        assertEquals("the local entry keeps its slot and city", local.copy(notes = "local\nremote\nform", overallSeverity = 6), stored)
        runBlocking {
            assertEquals(setOf(DiarySymptom(5L, 1L, 4), DiarySymptom(5L, cough.id, null)), entries.getDiarySymptomsForEntry(5L).toSet())
        }
        assertEquals(listOf(PendingRemoteCleanup(id = 1L, kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 5L)), cleanups.cleanups)
        assertEquals(1, cleanupsQueued)
    }

    @Test
    fun `a synthetic symptom without its record is dropped`() {
        save(form(symptoms = mapOf(1L to 2, -9L to 5)))

        val stored = entries.entries.single()
        runBlocking { assertEquals(listOf(DiarySymptom(stored.id, 1L, 2)), entries.getDiarySymptomsForEntry(stored.id)) }
        assertTrue(created.isEmpty())
    }

    @Test
    fun `removing the last symptom keeps the entry with no symptom rows`() {
        val local = DiaryEntry(id = 5L, date = DAY, notes = "note")
        runBlocking {
            entries.insertEntry(local)
            entries.insertDiarySymptom(DiarySymptom(5L, 1L, 3))
        }

        save(form(existingEntry = local, notes = "", symptoms = emptyMap()))

        assertEquals(listOf(5L), entries.entries.map { it.id })
        runBlocking { assertTrue(entries.getDiarySymptomsForEntry(5L).isEmpty()) }
        assertEquals(emptyList<DiarySymptom>(), saved.single().second)
    }

    @Test
    fun `when the one-entry guard aborts the insert, the form folds into the entry written meanwhile`() {
        val racing = DiaryEntry(id = 5L, date = DAY, notes = "racing")
        var lookups = 0
        val raceOnce = object : IDiaryEntryRepository by entries {
            override suspend fun getEntriesForDate(date: String, targetUid: String?): List<DiaryEntry> =
                if (lookups++ == 0) emptyList() else entries.getEntriesForDate(date, targetUid)

            override suspend fun insertEntry(entry: DiaryEntry): Long {
                entries.insertEntry(racing)
                throw abort(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE)
            }
        }

        save(form(notes = "mine", symptoms = mapOf(1L to 1)), repository = raceOnce)

        assertEquals(listOf(racing.copy(notes = "racing\nmine")), entries.entries)
        runBlocking { assertEquals(listOf(DiarySymptom(5L, 1L, 1)), entries.getDiarySymptomsForEntry(5L)) }
        assertEquals(1, saved.size)
        assertEquals(0, cleanupsQueued)
    }

    @Test
    fun `an abort that is not the one-entry rule, or finds no entry to fold into, propagates`() {
        val otherAbort = abort("FOREIGN KEY constraint failed")
        val failing = object : IDiaryEntryRepository by entries {
            override suspend fun insertEntry(entry: DiaryEntry): Long = throw otherAbort
        }
        assertSame(otherAbort, saveFailure(failing))

        val guardAbort = abort(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE)
        val noEntryAfterAll = object : IDiaryEntryRepository by entries {
            override suspend fun insertEntry(entry: DiaryEntry): Long = throw guardAbort
        }
        assertSame(guardAbort, saveFailure(noEntryAfterAll))
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `a retry that aborts again propagates and reports nothing`() {
        val racing = DiaryEntry(id = 5L, date = DAY, notes = "racing")
        val secondAbort = abort("UNIQUE constraint failed: diary_entries.date, diary_entries.target_uid")
        var lookups = 0
        val abortsTwice = object : IDiaryEntryRepository by entries {
            override suspend fun getEntriesForDate(date: String, targetUid: String?): List<DiaryEntry> =
                if (lookups++ == 0) emptyList() else listOf(racing)

            override suspend fun insertEntry(entry: DiaryEntry): Long = throw abort(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE)

            override suspend fun updateEntry(entry: DiaryEntry) = throw secondAbort
        }

        assertSame(secondAbort, saveFailure(abortsTwice))
        assertTrue(saved.isEmpty())
        assertEquals(0, cleanupsQueued)
    }

    private fun saveFailure(repository: IDiaryEntryRepository): Throwable? =
        try {
            save(form(notes = "x"), repository = repository)
            fail("expected the save to throw")
            null
        } catch (e: RuntimeException) {
            e
        }

    private fun allergen(name: String, entryId: Long = 0L, id: Long = 0L) =
        AllergenEntry(id = id, diaryEntryId = entryId, name = name, category = AllergenCategory.ANIMAL)

    private fun abort(message: String) = RuntimeException(message)

    private companion object {
        const val DAY = "2026-05-04"
    }
}
