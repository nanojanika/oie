package ee.nano.data.repository.contract

import android.database.sqlite.SQLiteConstraintException
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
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

    protected abstract suspend fun seedDiarySymptom(symptom: DiarySymptom)
    protected abstract suspend fun seedAllergen(allergen: AllergenEntry)
    protected abstract suspend fun seedSymptomMark(mark: SymptomMark)
    protected abstract suspend fun seedQuickMark(mark: QuickMark)

    private fun entry(date: String, targetUid: String? = null, notes: String = "", id: Long = 0) =
        DiaryEntry(id = id, date = date, notes = notes, createdAt = 1_000L, targetUid = targetUid)

    private fun allergen(entryId: Long, name: String) =
        AllergenEntry(diaryEntryId = entryId, name = name, category = AllergenCategory.FOOD)

    private fun assertAborts(message: String, write: suspend () -> Unit) {
        val thrown = assertThrows(SQLiteConstraintException::class.java) { runBlocking { write() } }
        assertTrue(thrown.message.orEmpty(), thrown.message.orEmpty().contains(message))
    }

    @Test
    fun `absent rows read empty, null or false`() = runBlocking {
        assertNull(repository.getEntryById(7))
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
        seedAllergen(allergen(before, "maapähkel"))
        seedAllergen(allergen(first, "piim"))
        seedAllergen(allergen(last, "muna"))
        seedAllergen(allergen(child, "kass"))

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

    private companion object {
        const val DAY = "2026-06-15"
        const val MONTH_START = "2026-06-01"
        const val MONTH_END = "2026-06-30"
    }
}
