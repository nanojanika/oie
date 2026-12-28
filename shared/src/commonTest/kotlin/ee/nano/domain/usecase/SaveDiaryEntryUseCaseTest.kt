package ee.nano.domain.usecase

import androidx.sqlite.SQLiteException
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithRows
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakePersonCacheRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.TestClock
import ee.nano.domain.sync.RemoteCleanupFlush
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.util.DefaultClock
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail

class SaveDiaryEntryUseCaseTest {

    private val catalog = FakeSymptomCatalogRepository(
        listOf(SymptomRecord(id = 1L, nameEt = "Nohu", icon = "🤧"), SymptomRecord(id = 2L, nameEt = "Silmasügelus", icon = "👁")),
    )
    private val cleanups = FakePendingCleanupRepository()
    private val entries = FakeDiaryEntryRepository(catalog = catalog, pendingCleanups = cleanups)
    private val dayLocks = DayWriteLocks()

    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val router = remoteWriteRouter(sync, FakeUserProfileRepository(), symptomCatalog = catalog)

    private fun remoteWriteRouter(sync: FakeSyncRoles, profileStore: FakeUserProfileRepository, symptomCatalog: ISymptomCatalogRepository) =
        RemoteWriteRouter(
            syncAuth = sync,
            diaryWrites = sync,
            medicationWrites = sync,
            profileStore = profileStore,
            personCache = FakePersonCacheRepository(profileStore),
            ownRemoteData = sync,
            linkedChildrenData = sync,
            dependentsData = sync,
            listenerSettlement = sync,
            remoteDeletes = PassThroughRemoteDeletes,
            symptomCatalog = symptomCatalog,
            currentStationId = { profileStore.getSelectedStation().id },
            clock = DefaultClock(),
        )

    private val uploads get() = sync.calls.filter { it.name == "uploadDiaryEntryFull" }

    @Suppress("UNCHECKED_CAST")
    private val saved: List<Triple<DiaryEntry, List<DiarySymptom>, List<AllergenEntry>>>
        get() = uploads.map { Triple(it.args[1] as DiaryEntry, it.args[2] as List<DiarySymptom>, it.args[3] as List<AllergenEntry>) }

    private val created: List<SymptomRecord>
        get() = catalog.symptoms.filter { it.id !in setOf(1L, 2L) }
    private var cleanupsQueued = 0
    private val flush = RemoteCleanupFlush {
        cleanupsQueued++
        Job().apply { complete() }
    }
    private val clock = TestClock("2026-06-15T08:00:00Z")

    private fun useCase(diaryEntries: IDiaryEntryRepository = entries) = SaveDiaryEntryUseCase(diaryEntries, catalog, router, flush, dayLocks, clock)

    private fun form(
        existingEntry: DiaryEntry? = null,
        notes: String = "",
        overallSeverity: Int = 5,
        symptoms: Map<Long, Int?> = emptyMap(),
        allergens: List<AllergenEntry> = emptyList(),
        stationId: Int = 23,
        targetUid: String? = null,
    ) = SaveDiaryEntryUseCase.EntryForm(DAY, existingEntry, TimeSlot.MORNING, null, overallSeverity, notes, symptoms, allergens, stationId, targetUid)

    private suspend fun save(form: SaveDiaryEntryUseCase.EntryForm, synced: List<SymptomRecord> = emptyList(), repository: IDiaryEntryRepository = entries) =
        useCase(repository)(form, synced)

    @Test
    fun `a new entry is inserted with its symptoms and allergens and reported once`() = runTest {
        save(form(notes = "first", symptoms = mapOf(1L to 3), allergens = listOf(allergen("Kass", id = 9))))

        val stored = entries.entries.single()
        assertEquals("first", stored.notes)
        assertEquals(TimeSlot.MORNING, stored.timeSlot)
        assertEquals(23, stored.stationId)
        assertNotEquals(0L, stored.id, "a new entry gets a minted id")
        assertEquals(clock.nowMillis(), stored.createdAt, "a new entry is recorded at the clock's time")
        assertEquals(listOf(DiarySymptom(stored.id, 1L, 3)), entries.getDiarySymptomsForEntry(stored.id))
        assertEquals(listOf("Kass"), entries.getAllergensForEntryOnce(stored.id).map { it.name })
        assertEquals(stored, saved.single().first)
        assertEquals(0L, saved.single().third.single().id)
        assertEquals(0, cleanupsQueued)
    }

    @Test
    fun `the entry is uploaded to the person the form was saved for`() = runTest {
        save(form(notes = "lapse oma", targetUid = "child"))

        assertEquals("child", uploads.single().args[0])
        assertEquals(0, cleanupsQueued)
    }

    @Test
    fun `a synced-only entry keeps its id when it is first saved locally`() = runTest {
        val synced = DiaryEntry(id = 77L, date = DAY, notes = "remote")

        save(form(existingEntry = synced, notes = "edited"))

        assertEquals(77L, entries.entries.single().id)
        assertEquals("edited", entries.entries.single().notes)
        assertTrue(cleanups.cleanups.isEmpty())
    }

    @Test
    fun `an edit of the local entry rewrites it from the form and replaces its rows`() = runTest {
        val local = DiaryEntry(id = 5L, date = DAY, notes = "old", overallSeverity = 8, stationId = 1)
        entries.insertEntry(local)
        entries.insertDiarySymptom(DiarySymptom(5L, 2L, 4))
        entries.insertAllergen(allergen("Tolm", entryId = 5L))

        save(form(existingEntry = local, notes = "new", overallSeverity = 2, symptoms = mapOf(1L to null), stationId = 23))

        val stored = entries.entries.single()
        assertEquals(local.copy(notes = "new", overallSeverity = 2, timeSlot = TimeSlot.MORNING, stationId = 23), stored)
        assertEquals(listOf(DiarySymptom(5L, 1L, null)), entries.getDiarySymptomsForEntry(5L))
        assertTrue(entries.getAllergensForEntryOnce(5L).isEmpty())
        assertEquals(0, cleanupsQueued)
    }

    @Test
    fun `a fold whose upload read fails still queues the cleanup of the synced entry`() = runTest {
        entries.insertEntry(DiaryEntry(id = 5L, date = DAY, notes = "local"))
        val brokenCatalog = object : ISymptomCatalogRepository by catalog {
            override suspend fun getAllSymptomsOnce(): List<SymptomRecord> = throw IllegalStateException("catalogue unreadable")
        }
        val useCase = SaveDiaryEntryUseCase(
            entries,
            catalog,
            remoteWriteRouter(sync, FakeUserProfileRepository(), symptomCatalog = brokenCatalog),
            flush,
            dayLocks,
            clock
        )

        val thrown = runCatching {
            useCase(form(existingEntry = DiaryEntry(id = 77L, date = DAY, notes = "remote"), symptoms = mapOf(1L to 2)), emptyList())
        }.exceptionOrNull()

        assertEquals("catalogue unreadable", thrown?.message)
        assertEquals(listOf(77L to 5L), cleanups.cleanups.map { it.loserId to it.survivorId })
    }

    @Test
    fun `an edit whose row write aborts leaves the entry and its old rows and reports nothing`() = runTest {
        val local = DiaryEntry(id = 5L, date = DAY, notes = "old", overallSeverity = 8, stationId = 1)
        entries.insertEntry(local)
        entries.insertDiarySymptom(DiarySymptom(5L, 2L, 4))
        entries.insertAllergen(allergen("Tolm", entryId = 5L))
        seedOtherDaysAllergen()
        val failingAllergen = object : IDiaryEntryRepository by entries {
            override suspend fun replaceEntryRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>) =
                entries.replaceEntryRows(entry, symptoms, allergens + allergen("Kass", entryId = 5L, id = OTHER_ALLERGEN_ID))
        }

        val thrown = runCatching {
            save(form(existingEntry = local, notes = "new", symptoms = mapOf(1L to 3), allergens = listOf(allergen("Piim"))), repository = failingAllergen)
        }.exceptionOrNull()

        assertTrue(thrown is SQLiteException, thrown.toString())
        assertEquals(local, entries.entries.first { it.id == 5L })
        assertEquals(listOf(DiarySymptom(5L, 2L, 4)), entries.getDiarySymptomsForEntry(5L))
        assertEquals(listOf("Tolm"), entries.getAllergensForEntryOnce(5L).map { it.name })
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `a form opened on a synced entry folds into the day's local entry and queues the synced one's cleanup`() = runTest {
        val local = DiaryEntry(id = 5L, date = DAY, notes = "local", overallSeverity = 3, timeSlot = TimeSlot.EVENING, stationId = 1)
        entries.insertEntry(local)
        entries.insertDiarySymptom(DiarySymptom(5L, 1L, 2))
        val synced = DiaryEntry(id = 77L, date = DAY, notes = "remote")
        val syncedRecords = listOf(
            SymptomRecord(id = -1L, nameEt = " Nohu ", icon = "🤧"),
            SymptomRecord(id = -2L, nameEt = "Köha", icon = "😮‍💨"),
        )

        save(form(existingEntry = synced, notes = "remote\nform", overallSeverity = 6, symptoms = mapOf(-1L to 4, -2L to null)), syncedRecords)

        val cough = created.single()
        assertEquals(SymptomRecord(id = cough.id, nameEt = "Köha", icon = "😮‍💨", isCustom = true), cough)
        val stored = entries.entries.single()
        assertEquals(local.copy(notes = "local\nremote\nform", overallSeverity = 6), stored, "the local entry keeps its slot and city")
        assertEquals(setOf(DiarySymptom(5L, 1L, 4), DiarySymptom(5L, cough.id, null)), entries.getDiarySymptomsForEntry(5L).toSet())
        assertEquals(listOf(PendingRemoteCleanup(id = 1L, kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 5L)), cleanups.cleanups)
        assertEquals(1, cleanupsQueued)
        assertEquals(
            setOf("Nohu", "Köha"),
            (uploads.single().args[4] as List<*>).map { (it as SymptomRecord).nameEt }.toSet(),
            "the upload carries the records of its symptoms, the one just created included"
        )
    }

    @Test
    fun `a fold whose row write aborts leaves the local entry and its rows and queues no cleanup`() = runTest {
        val local = DiaryEntry(id = 5L, date = DAY, notes = "local", overallSeverity = 3)
        entries.insertEntry(local)
        entries.insertDiarySymptom(DiarySymptom(5L, 1L, 2))
        seedOtherDaysAllergen()
        val failing = object : IDiaryEntryRepository by entries {
            override suspend fun replaceEntryRowsQueuingCleanup(
                entry: DiaryEntry,
                symptoms: List<DiarySymptom>,
                allergens: List<AllergenEntry>,
                cleanup: PendingRemoteCleanup,
            ) = entries.replaceEntryRowsQueuingCleanup(entry, symptoms, allergens + allergen("Kass", entryId = 5L, id = OTHER_ALLERGEN_ID), cleanup)
        }

        val thrown = runCatching {
            save(form(existingEntry = DiaryEntry(id = 77L, date = DAY, notes = "remote"), notes = "form", symptoms = mapOf(1L to 4)), repository = failing)
        }.exceptionOrNull()

        assertTrue(thrown is SQLiteException, thrown.toString())
        assertEquals(local, entries.entries.first { it.id == 5L })
        assertEquals(listOf(DiarySymptom(5L, 1L, 2)), entries.getDiarySymptomsForEntry(5L))
        assertTrue(saved.isEmpty())
        assertTrue(cleanups.cleanups.isEmpty())
        assertEquals(0, cleanupsQueued)
    }

    @Test
    fun `a synthetic symptom without its record is dropped`() = runTest {
        save(form(symptoms = mapOf(1L to 2, -9L to 5)))

        val stored = entries.entries.single()
        assertEquals(listOf(DiarySymptom(stored.id, 1L, 2)), entries.getDiarySymptomsForEntry(stored.id))
        assertTrue(created.isEmpty())
    }

    @Test
    fun `removing the last symptom keeps the entry with no symptom rows`() = runTest {
        val local = DiaryEntry(id = 5L, date = DAY, notes = "note")
        entries.insertEntry(local)
        entries.insertDiarySymptom(DiarySymptom(5L, 1L, 3))

        save(form(existingEntry = local, notes = "", symptoms = emptyMap()))

        assertEquals(listOf(5L), entries.entries.map { it.id })
        assertTrue(entries.getDiarySymptomsForEntry(5L).isEmpty())
        assertEquals(emptyList<DiarySymptom>(), saved.single().second)
    }

    @Test
    fun `when the one-entry guard aborts the insert - the form folds into the entry written meanwhile`() = runTest {
        val racing = DiaryEntry(id = 5L, date = DAY, notes = "racing")
        var lookups = 0
        val raceOnce = object : IDiaryEntryRepository by entries {
            override suspend fun getEntryWithRowsForDate(date: String, targetUid: String?): DiaryEntryWithRows? =
                if (lookups++ == 0) null else entries.getEntryWithRowsForDate(date, targetUid)

            override suspend fun insertEntryWithRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>): Long {
                entries.insertEntry(racing)
                throw abort(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE)
            }
        }

        save(form(notes = "mine", symptoms = mapOf(1L to 1)), repository = raceOnce)

        assertEquals(listOf(racing.copy(notes = "racing\nmine")), entries.entries)
        assertEquals(listOf(DiarySymptom(5L, 1L, 1)), entries.getDiarySymptomsForEntry(5L))
        assertEquals(1, saved.size)
        assertEquals(0, cleanupsQueued)
    }

    @Test
    fun `a new entry whose symptom row aborts is not stored and not uploaded`() = runTest {
        val thrown = runCatching { save(form(notes = "uus", symptoms = mapOf(1L to 2, NO_SUCH_SYMPTOM to 1))) }.exceptionOrNull()

        assertTrue(thrown is SQLiteException, thrown.toString())
        assertTrue(entries.entries.isEmpty())
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `an abort that is not the one-entry rule - or finds no entry to fold into - propagates`() = runTest {
        val otherAbort = abort("FOREIGN KEY constraint failed")
        val failing = object : IDiaryEntryRepository by entries {
            override suspend fun insertEntryWithRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>): Long = throw otherAbort
        }
        assertSame(otherAbort, saveFailure(failing))

        val guardAbort = abort(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE)
        val noEntryAfterAll = object : IDiaryEntryRepository by entries {
            override suspend fun insertEntryWithRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>): Long = throw guardAbort
        }
        assertSame(guardAbort, saveFailure(noEntryAfterAll))
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `a retry that aborts again propagates and reports nothing`() = runTest {
        val racing = DiaryEntry(id = 5L, date = DAY, notes = "racing")
        val secondAbort = abort("UNIQUE constraint failed: diary_entries.date, diary_entries.target_uid")
        var lookups = 0
        val abortsTwice = object : IDiaryEntryRepository by entries {
            override suspend fun getEntryWithRowsForDate(date: String, targetUid: String?): DiaryEntryWithRows? =
                if (lookups++ == 0) null else DiaryEntryWithRows(racing, emptyList(), emptyList())

            override suspend fun insertEntryWithRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>): Long =
                throw abort(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE)

            override suspend fun replaceEntryRows(entry: DiaryEntry, symptoms: List<DiarySymptom>, allergens: List<AllergenEntry>) =
                throw secondAbort
        }

        assertSame(secondAbort, saveFailure(abortsTwice))
        assertTrue(saved.isEmpty())
        assertEquals(0, cleanupsQueued)
    }

    private suspend fun saveFailure(repository: IDiaryEntryRepository): Throwable? =
        try {
            save(form(notes = "x"), repository = repository)
            fail("expected the save to throw")
        } catch (e: RuntimeException) {
            e
        }

    private suspend fun seedOtherDaysAllergen() {
        entries.insertEntry(DiaryEntry(id = 9L, date = "2026-05-05"))
        entries.insertAllergen(allergen("Kask", entryId = 9L, id = OTHER_ALLERGEN_ID))
    }

    private fun allergen(name: String, entryId: Long = 0L, id: Long = 0L) =
        AllergenEntry(id = id, diaryEntryId = entryId, name = name, category = AllergenCategory.ANIMAL)

    private fun abort(message: String) = RuntimeException(message)

    private companion object {
        const val DAY = "2026-05-04"
        const val OTHER_ALLERGEN_ID = 404L
        const val NO_SUCH_SYMPTOM = 999L
    }
}

private object PassThroughRemoteDeletes : RemoteDeleteQueue {
    override fun queueRemoteDelete(kind: String, remoteId: Long, targetUid: String?, sendTo: String?) = Unit

    override suspend fun deleteRowsAndQueue(kind: String, targetUid: String?, sendTo: () -> String?, deleteRows: suspend () -> List<Long>) {
        val _ = deleteRows()
    }

    override fun forgetRemoteDelete(kind: String, remoteId: Long, targetUid: String?, upload: () -> Unit) = upload()

    override suspend fun dropRemoteDelete(kind: String, remoteId: Long, targetUid: String?) = Unit

    override fun forgetRemoteDeleteUnlessKept(kind: String, remoteId: Long, targetUid: String?, keptBeside: List<Long>, upload: () -> Unit) = upload()

    override suspend fun queueStatusChange(courseId: Long, status: MedicationStatus, derivedFrom: Long, targetUid: String?) = Unit
}
