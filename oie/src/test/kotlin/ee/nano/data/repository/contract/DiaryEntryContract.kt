package ee.nano.data.repository.contract

import android.database.sqlite.SQLiteConstraintException
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithRows
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IDiaryEntryRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

abstract class DiaryEntryContract : RepositoryContract<IDiaryEntryRepository>() {

    protected abstract suspend fun seedSymptomRecord(symptomId: Long)
    protected abstract suspend fun seedSymptomMark(mark: SymptomMark)
    protected abstract suspend fun seedQuickMark(mark: QuickMark)

    protected abstract suspend fun queuedCleanups(): List<PendingRemoteCleanup>

    private suspend fun seedDiarySymptom(symptom: DiarySymptom) {
        seedSymptomRecord(symptom.symptomId)
        repository.insertDiarySymptom(symptom)
    }

    private fun entry(date: String, targetUid: String? = null, notes: String = "", id: Long = 0) =
        DiaryEntry(id = id, date = date, notes = notes, createdAt = 1_000L, targetUid = targetUid, syncState = SyncState.PENDING, updatedAt = CONTRACT_STAMP)

    private fun allergen(entryId: Long, name: String) =
        AllergenEntry(diaryEntryId = entryId, name = name, category = AllergenCategory.FOOD)

    private fun assertAborts(message: String, write: suspend () -> Unit) {
        val thrown = assertThrows(SQLiteConstraintException::class.java) { runBlocking { write() } }
        assertTrue(thrown.message.orEmpty(), thrown.message.orEmpty().contains(message))
    }

    @Test
    fun `absent rows read empty, null or false`() = runBlocking {
        assertNull(repository.getEntryById(7))
        assertEquals(emptyList<DiaryEntry>(), repository.getEntriesForDate(DAY, null))
        assertEquals(emptyList<String>(), repository.getDatesWithEntries(MONTH, null))
        assertEquals(emptyList<DiarySymptom>(), repository.getDiarySymptomsForEntry(7))
        assertEquals(emptyList<AllergenEntry>(), repository.getAllergensForEntryOnce(7))
        assertEquals(emptyList<DiaryEntry>(), repository.getEntriesInRange(MONTH_START, MONTH_END, null))
        assertEquals(emptyList<DiarySymptom>(), repository.getDiarySymptomsInRange(MONTH_START, MONTH_END, null))
        assertEquals(emptyList<AllergenEntry>(), repository.getAllergensInRange(MONTH_START, MONTH_END, null))
        assertEquals(emptyList<DiaryEntry>(), repository.getEntriesWithSymptomsInRange(listOf(1), MONTH_START, MONTH_END, null))
        assertEquals(emptyList<String>(), repository.getDatesWithSymptomsInRange(listOf(1), MONTH_START, MONTH_END, null))
        assertFalse(repository.hasAnyDiaryData(null))
    }

    @Test
    fun `an entry is read back whole under the id it returns, and ids are not reused`() = runBlocking {
        val whole = entry(DAY, notes = "nohu").copy(timeSlot = TimeSlot.HOURLY, hour = 14, overallSeverity = 8, stationId = 7)
        val first = repository.insertEntry(whole)
        val second = repository.insertEntry(entry("2026-06-16", targetUid = "child"))

        assertEquals(1L, first)
        assertEquals(2L, second)
        assertEquals(whole.copy(id = first), repository.getEntryById(first))
        assertEquals(entry("2026-06-16", targetUid = "child", id = second), repository.getEntryById(second))

        repository.deleteEntry(entry("2026-06-16", targetUid = "child", id = second))
        assertEquals(3L, repository.insertEntry(entry("2026-06-17")))
    }

    @Test
    fun `entries read by date, for the asked person only, within inclusive bounds`() = runBlocking {
        repository.insertEntry(entry("2026-05-31"))
        repository.insertEntry(entry(MONTH_END))
        repository.insertEntry(entry(DAY))
        repository.insertEntry(entry(MONTH_START))
        repository.insertEntry(entry(DAY, targetUid = "child"))
        repository.insertEntry(entry("2026-07-01"))

        assertEquals(listOf(MONTH_START, DAY, MONTH_END), repository.getEntriesInRange(MONTH_START, MONTH_END, null).map { it.date })
        assertEquals(listOf(DAY), repository.getEntriesInRange(MONTH_START, MONTH_END, "child").map { it.date })
        assertEquals(emptyList<DiaryEntry>(), repository.getEntriesInRange(MONTH_START, MONTH_END, "other"))
    }

    @Test
    fun `symptoms and allergens read by their entry's date and person`() = runBlocking {
        val before = repository.insertEntry(entry("2026-05-31"))
        val first = repository.insertEntry(entry(MONTH_START))
        val last = repository.insertEntry(entry(MONTH_END))
        val child = repository.insertEntry(entry(DAY, targetUid = "child"))
        seedDiarySymptom(DiarySymptom(before, 1, severity = 2))
        seedDiarySymptom(DiarySymptom(first, 1, severity = 3))
        seedDiarySymptom(DiarySymptom(last, 2, severity = null))
        seedDiarySymptom(DiarySymptom(child, 1, severity = 5))
        repository.insertAllergen(allergen(before, "maapähkel"))
        repository.insertAllergen(allergen(first, "piim"))
        repository.insertAllergen(allergen(last, "muna"))
        repository.insertAllergen(allergen(child, "kass"))

        assertEquals(
            setOf(DiarySymptom(first, 1, severity = 3), DiarySymptom(last, 2, severity = null)),
            repository.getDiarySymptomsInRange(MONTH_START, MONTH_END, null).toSet(),
        )
        assertEquals(setOf("piim", "muna"), repository.getAllergensInRange(MONTH_START, MONTH_END, null).map { it.name }.toSet())
        assertEquals(listOf(DiarySymptom(child, 1, severity = 5)), repository.getDiarySymptomsInRange(MONTH_START, MONTH_END, "child"))
        assertEquals(listOf("kass"), repository.getAllergensInRange(MONTH_START, MONTH_END, "child").map { it.name })
    }

    @Test
    fun `a diary symptom written again for the same entry and symptom replaces the first`() = runBlocking {
        val id = repository.insertEntry(entry(DAY))
        seedDiarySymptom(DiarySymptom(id, 1, severity = 2))
        seedDiarySymptom(DiarySymptom(id, 1, severity = 4))

        assertEquals(listOf(DiarySymptom(id, 1, severity = 4)), repository.getDiarySymptomsInRange(DAY, DAY, null))
    }

    @Test
    fun `entries and dates with any of the asked symptoms come once each, for the asked person only`() = runBlocking {
        val late = repository.insertEntry(entry(MONTH_END))
        val early = repository.insertEntry(entry(MONTH_START))
        val other = repository.insertEntry(entry(DAY))
        val child = repository.insertEntry(entry(DAY, targetUid = "child"))
        seedDiarySymptom(DiarySymptom(late, 1))
        seedDiarySymptom(DiarySymptom(late, 2))
        seedDiarySymptom(DiarySymptom(early, 2))
        seedDiarySymptom(DiarySymptom(other, 3))
        seedDiarySymptom(DiarySymptom(child, 1))

        assertEquals(listOf(early, late), repository.getEntriesWithSymptomsInRange(listOf(1, 2), MONTH_START, MONTH_END, null).map { it.id })
        assertEquals(
            listOf(MONTH_START, MONTH_END),
            repository.getDatesWithSymptomsInRange(listOf(1, 2), MONTH_START, MONTH_END, null).sorted(),
        )
        assertEquals(listOf(child), repository.getEntriesWithSymptomsInRange(listOf(1), MONTH_START, MONTH_END, "child").map { it.id })
        assertEquals(emptyList<String>(), repository.getDatesWithSymptomsInRange(listOf(9), MONTH_START, MONTH_END, null))
    }

    @Test
    fun `any entry, day mark or quick mark of the person counts as diary data, another person's does not`() = runBlocking {
        repository.insertEntry(entry(DAY, targetUid = "entry"))
        seedSymptomMark(SymptomMark(date = DAY, createdAt = 1, targetUid = "mark"))
        seedQuickMark(QuickMark(date = DAY, icon = "🤧", createdAt = 1, targetUid = "quick"))

        assertTrue(repository.hasAnyDiaryData("entry"))
        assertTrue(repository.hasAnyDiaryData("mark"))
        assertTrue(repository.hasAnyDiaryData("quick"))
        assertFalse(repository.hasAnyDiaryData(null))
        assertFalse(repository.hasAnyDiaryData("other"))

        repository.insertEntry(entry(DAY))
        assertTrue(repository.hasAnyDiaryData(null))
    }

    @Test
    fun `a second self entry on a date aborts with the guard's message and leaves the first`() = runBlocking<Unit> {
        val first = repository.insertEntry(entry(DAY, notes = "first"))

        assertAborts(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE) { repository.insertEntry(entry(DAY, notes = "second")) }
        assertAborts(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE) { repository.insertEntry(entry(DAY, notes = "third", id = 9)) }

        assertEquals(listOf(entry(DAY, notes = "first", id = first)), repository.getEntriesInRange(DAY, DAY, null))
        assertNull(repository.getEntryById(9))
        repository.insertEntry(entry("2026-06-16"))
        repository.insertEntry(entry(DAY, targetUid = "child"))
    }

    @Test
    fun `a linked person's second entry on a date aborts on the unique index`() = runBlocking {
        repository.insertEntry(entry(DAY, targetUid = "child", notes = "first"))

        assertAborts("UNIQUE constraint failed: diary_entries.date, diary_entries.target_uid") {
            repository.insertEntry(entry(DAY, targetUid = "child", notes = "second"))
        }
        assertEquals(listOf("first"), repository.getEntriesInRange(DAY, DAY, "child").map { it.notes })
    }

    @Test
    fun `an entry with a stored id aborts`() = runBlocking {
        val id = repository.insertEntry(entry(DAY))

        assertThrows(SQLiteConstraintException::class.java) { runBlocking { repository.insertEntry(entry("2026-06-16", id = id)) } }
        assertEquals(listOf(DAY), repository.getEntriesInRange(MONTH_START, MONTH_END, null).map { it.date })
    }

    @Test
    fun `the day's entry and the month's dates read for the asked person only`() = runBlocking {
        val self = repository.insertEntry(entry(DAY, notes = "mina"))
        repository.insertEntry(entry(MONTH_END))
        repository.insertEntry(entry("2026-05-15"))
        repository.insertEntry(entry(DAY, targetUid = "child"))
        repository.insertEntry(entry("2026-06-20", targetUid = "child"))

        assertEquals(listOf(entry(DAY, notes = "mina", id = self)), repository.getEntriesForDate(DAY, null))
        assertEquals(listOf(DAY), repository.getEntriesForDate(DAY, "child").map { it.date })
        assertEquals(emptyList<DiaryEntry>(), repository.getEntriesForDate(DAY, "other"))
        assertEquals(listOf(DAY, MONTH_END), repository.getDatesWithEntries(MONTH, null).sorted())
        assertEquals(listOf(DAY, "2026-06-20"), repository.getDatesWithEntries(MONTH, "child").sorted())
        assertEquals(emptyList<String>(), repository.getDatesWithEntries("2026-07", null))
    }

    @Test
    fun `the month's dates keep a date synced unpadded or with a time`() = runBlocking {
        repository.insertEntry(entry("2026-06-9"))
        repository.insertEntry(entry("2026-06-31T08:00"))
        repository.insertEntry(entry("2026-060-01"))

        assertEquals(listOf("2026-06-31T08:00", "2026-06-9"), repository.getDatesWithEntries(MONTH, null).sorted())
    }

    @Test
    fun `an update rewrites the stored row whole, and an absent id changes nothing`() = runBlocking {
        val id = repository.insertEntry(entry(DAY, notes = "enne"))
        val rewritten = entry(DAY, notes = "pärast", id = id).copy(timeSlot = TimeSlot.HOURLY, hour = 9, overallSeverity = 2, stationId = 4)

        repository.updateEntry(rewritten)
        repository.updateEntry(entry(MONTH_END, notes = "puudub", id = 99))

        assertEquals(rewritten, repository.getEntryById(id))
        assertNull(repository.getEntryById(99))
        assertEquals(listOf(rewritten), repository.getEntriesInRange(MONTH_START, MONTH_END, null))
    }

    @Test
    fun `moving an entry onto a date its person already holds aborts and leaves both rows`() = runBlocking<Unit> {
        val held = repository.insertEntry(entry(DAY, notes = "held"))
        val moved = repository.insertEntry(entry(MONTH_END, notes = "moved"))
        val childHeld = repository.insertEntry(entry(DAY, targetUid = "child", notes = "held"))
        val childMoved = repository.insertEntry(entry(MONTH_END, targetUid = "child", notes = "moved"))

        assertAborts(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE) { repository.updateEntry(entry(DAY, notes = "moved", id = moved)) }
        assertAborts("UNIQUE constraint failed: diary_entries.date, diary_entries.target_uid") {
            repository.updateEntry(entry(DAY, targetUid = "child", notes = "moved", id = childMoved))
        }

        assertEquals(listOf(held, moved), repository.getEntriesInRange(MONTH_START, MONTH_END, null).map { it.id })
        assertEquals(listOf(childHeld, childMoved), repository.getEntriesInRange(MONTH_START, MONTH_END, "child").map { it.id })
        assertEquals(entry(MONTH_END, notes = "moved", id = moved), repository.getEntryById(moved))
        repository.updateEntry(entry("2026-06-20", notes = "moved", id = moved))
        assertEquals("2026-06-20", repository.getEntryById(moved)?.date)
    }

    @Test
    fun `deleting an entry takes its symptoms and allergens with it and leaves the others`() = runBlocking {
        val gone = repository.insertEntry(entry(DAY))
        val kept = repository.insertEntry(entry(MONTH_END))
        seedDiarySymptom(DiarySymptom(gone, 1, severity = 2))
        seedDiarySymptom(DiarySymptom(kept, 1, severity = 4))
        repository.insertAllergen(allergen(gone, "piim"))
        val keptAllergen = repository.insertAllergen(allergen(kept, "muna"))

        repository.deleteEntry(entry(DAY, id = gone))
        repository.deleteEntry(entry(DAY, id = 99))

        assertNull(repository.getEntryById(gone))
        assertEquals(emptyList<DiarySymptom>(), repository.getDiarySymptomsForEntry(gone))
        assertEquals(emptyList<AllergenEntry>(), repository.getAllergensForEntryOnce(gone))
        assertEquals(listOf(DiarySymptom(kept, 1, severity = 4)), repository.getDiarySymptomsInRange(MONTH_START, MONTH_END, null))
        assertEquals(listOf(allergen(kept, "muna").copy(id = keptAllergen)), repository.getAllergensInRange(MONTH_START, MONTH_END, null))
    }

    @Test
    fun `an entry's symptoms and allergens read and delete for that entry only`() = runBlocking {
        val id = repository.insertEntry(entry(DAY))
        val other = repository.insertEntry(entry(MONTH_END))
        seedDiarySymptom(DiarySymptom(id, 1, severity = 2))
        seedDiarySymptom(DiarySymptom(id, 2, severity = null))
        seedDiarySymptom(DiarySymptom(id, 3, severity = 5))
        seedDiarySymptom(DiarySymptom(other, 1, severity = 1))
        repository.insertAllergen(allergen(id, "piim"))
        repository.insertAllergen(allergen(id, "muna"))
        repository.insertAllergen(allergen(other, "kass"))

        assertEquals(
            setOf(DiarySymptom(id, 1, severity = 2), DiarySymptom(id, 2, severity = null), DiarySymptom(id, 3, severity = 5)),
            repository.getDiarySymptomsForEntry(id).toSet(),
        )
        assertEquals(setOf("piim", "muna"), repository.getAllergensForEntryOnce(id).map { it.name }.toSet())

        repository.deleteDiarySymptom(id, 2)
        repository.deleteDiarySymptom(id, 9)
        assertEquals(setOf(1L, 3L), repository.getDiarySymptomsForEntry(id).map { it.symptomId }.toSet())

        repository.deleteDiarySymptomsByEntry(id)
        repository.deleteAllergensByEntry(id)
        assertEquals(emptyList<DiarySymptom>(), repository.getDiarySymptomsForEntry(id))
        assertEquals(emptyList<AllergenEntry>(), repository.getAllergensForEntryOnce(id))
        assertEquals(listOf(DiarySymptom(other, 1, severity = 1)), repository.getDiarySymptomsForEntry(other))
        assertEquals(listOf("kass"), repository.getAllergensForEntryOnce(other).map { it.name })
        assertEquals(entry(DAY, id = id), repository.getEntryById(id))
    }

    @Test
    fun `an entry reads with its own symptoms and allergens, by id and by its date and person`() = runBlocking {
        val id = repository.insertEntry(entry(DAY, notes = "nohu"))
        val child = repository.insertEntry(entry(DAY, targetUid = "child"))
        val bare = repository.insertEntry(entry(MONTH_END))
        seedDiarySymptom(DiarySymptom(id, 1, severity = 2))
        seedDiarySymptom(DiarySymptom(id, 2, severity = null))
        seedDiarySymptom(DiarySymptom(child, 1, severity = 5))
        val piim = repository.insertAllergen(allergen(id, "piim"))
        val muna = repository.insertAllergen(allergen(id, "muna"))
        val kass = repository.insertAllergen(allergen(child, "kass"))

        val own = DiaryEntryWithRows(
            entry(DAY, notes = "nohu", id = id),
            listOf(DiarySymptom(id, 1, severity = 2), DiarySymptom(id, 2, severity = null)),
            listOf(allergen(id, "piim").copy(id = piim), allergen(id, "muna").copy(id = muna)),
        )
        val childs = DiaryEntryWithRows(entry(DAY, targetUid = "child", id = child), listOf(DiarySymptom(child, 1, severity = 5)), listOf(allergen(child, "kass").copy(id = kass)))
        assertEquals(own.unordered(), repository.getEntryWithRows(id)?.unordered())
        assertEquals(own.unordered(), repository.getEntryWithRowsForDate(DAY, null)?.unordered())
        assertEquals(childs.unordered(), repository.getEntryWithRowsForDate(DAY, "child")?.unordered())
        assertEquals(DiaryEntryWithRows(entry(MONTH_END, id = bare), emptyList(), emptyList()), repository.getEntryWithRows(bare))
        assertNull(repository.getEntryWithRows(99))
        assertNull(repository.getEntryWithRowsForDate(MONTH_START, null))
        assertNull(repository.getEntryWithRowsForDate(DAY, "other"))
    }

    private fun DiaryEntryWithRows.unordered() = Triple(entry, symptoms.toSet(), allergens.toSet())

    @Test
    fun `an allergen is read back whole under the id it returns, and a stored id aborts`() = runBlocking<Unit> {
        val id = repository.insertEntry(entry(DAY))
        val whole = allergen(id, "piim").copy(severity = 5)
        val first = repository.insertAllergen(whole)
        val second = repository.insertAllergen(allergen(id, "muna"))

        assertEquals(1L, first)
        assertEquals(2L, second)
        assertEquals(setOf(whole.copy(id = first), allergen(id, "muna").copy(id = second)), repository.getAllergensForEntryOnce(id).toSet())
        assertThrows(SQLiteConstraintException::class.java) { runBlocking { repository.insertAllergen(allergen(id, "kass").copy(id = first)) } }
        assertEquals(setOf("piim", "muna"), repository.getAllergensForEntryOnce(id).map { it.name }.toSet())

        repository.deleteAllergensByEntry(id)
        assertEquals(3L, repository.insertAllergen(allergen(id, "kala")))
    }

    @Test
    fun `a symptom or allergen for an absent entry aborts on the foreign key`() = runBlocking<Unit> {
        seedSymptomRecord(1)

        assertAborts("FOREIGN KEY constraint failed") { repository.insertDiarySymptom(DiarySymptom(42, 1, severity = 2)) }
        assertAborts("FOREIGN KEY constraint failed") { repository.insertAllergen(allergen(42, "piim")) }

        assertEquals(emptyList<DiarySymptom>(), repository.getDiarySymptomsForEntry(42))
        assertEquals(emptyList<AllergenEntry>(), repository.getAllergensForEntryOnce(42))
    }

    @Test
    fun `a symptom missing from the catalog aborts on the foreign key`() = runBlocking<Unit> {
        val id = repository.insertEntry(entry(DAY))
        seedSymptomRecord(1)

        assertAborts("FOREIGN KEY constraint failed") { repository.insertDiarySymptom(DiarySymptom(id, 9, severity = 2)) }

        assertEquals(emptyList<DiarySymptom>(), repository.getDiarySymptomsForEntry(id))
    }

    @Test
    fun `replacing an entry's rows rewrites the entry and swaps only its own symptoms and allergens`() = runBlocking<Unit> {
        val id = repository.insertEntry(entry(DAY, notes = "vana"))
        val other = repository.insertEntry(entry("2026-06-16"))
        seedDiarySymptom(DiarySymptom(id, 1, severity = 2))
        seedDiarySymptom(DiarySymptom(other, 1, severity = 4))
        seedSymptomRecord(2)
        repository.insertAllergen(allergen(id, "piim"))
        repository.insertAllergen(allergen(other, "kass"))

        repository.replaceEntryRows(entry(DAY, notes = "uus", id = id), listOf(DiarySymptom(id, 2, severity = null)), listOf(allergen(id, "muna")))

        assertEquals(entry(DAY, notes = "uus", id = id), repository.getEntryById(id))
        assertEquals(listOf(DiarySymptom(id, 2, severity = null)), repository.getDiarySymptomsForEntry(id))
        assertEquals(listOf("muna"), repository.getAllergensForEntryOnce(id).map { it.name })
        assertEquals(listOf(DiarySymptom(other, 1, severity = 4)), repository.getDiarySymptomsForEntry(other))
        assertEquals(listOf("kass"), repository.getAllergensForEntryOnce(other).map { it.name })

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.replaceEntryRows(entry(DAY, notes = "x", id = id), emptyList(), listOf(allergen(other, "kala"))) }
        }
        assertEquals(entry(DAY, notes = "uus", id = id), repository.getEntryById(id))
        assertEquals(listOf("kass"), repository.getAllergensForEntryOnce(other).map { it.name })

        repository.replaceEntryRows(entry(DAY, notes = "", id = id), emptyList(), emptyList())
        assertEquals(emptyList<DiarySymptom>(), repository.getDiarySymptomsForEntry(id))
        assertEquals(emptyList<AllergenEntry>(), repository.getAllergensForEntryOnce(id))
    }

    @Test
    fun `an entry inserted with its rows stores them under its id, and an abort stores nothing`() = runBlocking<Unit> {
        seedSymptomRecord(1)
        val id = repository.insertEntryWithRows(entry(DAY, notes = "uus"), listOf(DiarySymptom(0, 1, severity = 3)), listOf(allergen(0, "piim")))

        assertEquals(entry(DAY, notes = "uus", id = id), repository.getEntryById(id))
        assertEquals(listOf(DiarySymptom(id, 1, severity = 3)), repository.getDiarySymptomsForEntry(id))
        assertEquals(listOf("piim"), repository.getAllergensForEntryOnce(id).map { it.name })

        val taken = repository.getAllergensForEntryOnce(id).single().id
        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { repository.insertEntryWithRows(entry("2026-06-16"), listOf(DiarySymptom(0, 1)), listOf(allergen(0, "kala").copy(id = taken))) }
        }
        assertEquals(emptyList<DiaryEntry>(), repository.getEntriesForDate("2026-06-16", null))
        assertEquals(listOf(DiarySymptom(id, 1, severity = 3)), repository.getDiarySymptomsForEntry(id))

        assertAborts(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE) {
            repository.insertEntryWithRows(entry(DAY), listOf(DiarySymptom(0, 1)), emptyList())
        }
        assertEquals(listOf(id), repository.getEntriesForDate(DAY, null).map { it.id })
    }

    @Test
    fun `an entry update with a new symptom is one write`() = runBlocking<Unit> {
        seedSymptomRecord(1)
        val id = repository.insertEntry(entry(DAY, notes = "vana"))

        repository.updateEntryWithSymptom(entry(DAY, notes = "uus", id = id), DiarySymptom(id, 1))
        assertEquals(entry(DAY, notes = "uus", id = id), repository.getEntryById(id))
        assertEquals(listOf(DiarySymptom(id, 1)), repository.getDiarySymptomsForEntry(id))

        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { repository.updateEntryWithSymptom(entry(DAY, notes = "x", id = id), DiarySymptom(id, NO_SUCH_SYMPTOM)) }
        }
        assertEquals(entry(DAY, notes = "uus", id = id), repository.getEntryById(id))
    }

    @Test
    fun `removing a symptom drops the entry only when nothing is left in it`() = runBlocking<Unit> {
        seedSymptomRecord(1)
        seedSymptomRecord(2)
        val bare = repository.insertEntryWithRows(entry(DAY), listOf(DiarySymptom(0, 1), DiarySymptom(0, 2)), emptyList())
        val noted = repository.insertEntryWithRows(entry("2026-06-16", notes = "märkus"), listOf(DiarySymptom(0, 1)), emptyList())
        val withAllergen = repository.insertEntryWithRows(entry("2026-06-17"), listOf(DiarySymptom(0, 1)), listOf(allergen(0, "kass")))

        assertFalse(repository.removeDiarySymptomOrEmptyEntry(entry(DAY, id = bare), 1))
        assertEquals(listOf(DiarySymptom(bare, 2)), repository.getDiarySymptomsForEntry(bare))
        assertTrue(repository.removeDiarySymptomOrEmptyEntry(entry(DAY, id = bare), 2))
        assertNull(repository.getEntryById(bare))

        assertFalse(repository.removeDiarySymptomOrEmptyEntry(entry("2026-06-16", id = noted), 1))
        assertEquals("märkus", repository.getEntryById(noted)?.notes)
        assertFalse(repository.removeDiarySymptomOrEmptyEntry(entry("2026-06-17", id = withAllergen), 1))
        assertEquals(withAllergen, repository.getEntryById(withAllergen)?.id)

        assertFalse("an entry no longer stored", repository.removeDiarySymptomOrEmptyEntry(entry(DAY, id = bare), 1))
    }

    @Test
    fun `a fold and the queued cleanup of what it replaced are one write`() = runBlocking<Unit> {
        seedSymptomRecord(1)
        val id = repository.insertEntry(entry(DAY, notes = "vana"))
        val other = repository.insertEntry(entry("2026-06-16"))
        val otherAllergen = repository.insertAllergen(allergen(other, "kass"))
        val cleanup = PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77, survivorId = id, targetUid = null)

        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { repository.replaceEntryRowsQueuingCleanup(entry(DAY, notes = "x", id = id), emptyList(), listOf(allergen(id, "kala").copy(id = otherAllergen)), cleanup) }
        }
        assertEquals(emptyList<PendingRemoteCleanup>(), queuedCleanups())
        assertEquals("vana", repository.getEntryById(id)?.notes)

        repository.replaceEntryRowsQueuingCleanup(entry(DAY, notes = "uus", id = id), listOf(DiarySymptom(id, 1)), emptyList(), cleanup)
        assertEquals("uus", repository.getEntryById(id)?.notes)
        assertEquals(listOf(77L to id), queuedCleanups().map { it.loserId to it.survivorId })
    }

    @Test
    fun `a replace whose re-insert aborts leaves the entry and its old rows as they were`() = runBlocking<Unit> {
        val id = repository.insertEntry(entry(DAY, notes = "vana"))
        val other = repository.insertEntry(entry("2026-06-16"))
        seedDiarySymptom(DiarySymptom(id, 1, severity = 2))
        seedSymptomRecord(2)
        val otherAllergen = repository.insertAllergen(allergen(other, "kass"))
        val ownAllergen = repository.insertAllergen(allergen(id, "piim"))

        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking {
                repository.replaceEntryRows(
                    entry(DAY, notes = "uus", id = id),
                    listOf(DiarySymptom(id, 2, severity = 5)),
                    listOf(allergen(id, "muna"), allergen(id, "kala").copy(id = otherAllergen)),
                )
            }
        }

        assertEquals(entry(DAY, notes = "vana", id = id), repository.getEntryById(id))
        assertEquals(listOf(DiarySymptom(id, 1, severity = 2)), repository.getDiarySymptomsForEntry(id))
        assertEquals(listOf(allergen(id, "piim").copy(id = ownAllergen)), repository.getAllergensForEntryOnce(id))
        assertEquals(listOf("kass"), repository.getAllergensForEntryOnce(other).map { it.name })
        assertEquals(ownAllergen + 1, repository.insertAllergen(allergen(id, "muna")))
    }

    private companion object {
        const val DAY = "2026-06-15"
        const val NO_SUCH_SYMPTOM = 999L
        const val MONTH = "2026-06"
        const val MONTH_START = "2026-06-01"
        const val MONTH_END = "2026-06-30"
    }
}
