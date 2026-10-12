package ee.nano.testsupport

import android.database.sqlite.SQLiteConstraintException
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [RobolectricSdk.TARGET])
class FakeSeedingTest {

    @Test
    fun `catalog seeds with id 0 each take the next id, and a repeated icon fails`() {
        val catalog = FakeSymptomCatalogRepository(
            symptoms = listOf(SymptomRecord(nameEt = "Nohu", icon = "🤧"), SymptomRecord(nameEt = "Köha", icon = "😷")),
            icons = listOf(CustomIcon(icon = "🌼"), CustomIcon(icon = "🌷")),
        )

        assertEquals(setOf(1L to "Nohu", 2L to "Köha"), catalog.symptoms.map { it.id to it.nameEt }.toSet())
        assertEquals(listOf(1L to "🌼", 2L to "🌷"), catalog.icons.map { it.id to it.icon })
        assertThrows(IllegalStateException::class.java) {
            FakeSymptomCatalogRepository(icons = listOf(CustomIcon(icon = "🌼"), CustomIcon(icon = "🌼")))
        }
    }

    @Test
    fun `day-mark seeds with id 0 each take the next id, and a second self mark on a date fails`() {
        val dayMarks = FakeDayMarkRepository(
            quickMarks = listOf(QuickMark(date = "2026-06-01", icon = "🤧"), QuickMark(date = "2026-06-02", icon = "🤧")),
            symptomMarks = listOf(SymptomMark(date = "2026-06-01"), SymptomMark(date = "2026-06-02")),
        )

        assertEquals(listOf(1L, 2L), dayMarks.quickMarks.map { it.id })
        assertEquals(listOf(1L, 2L), dayMarks.symptomMarks.map { it.id })
        assertThrows(SQLiteConstraintException::class.java) {
            FakeDayMarkRepository(symptomMarks = listOf(SymptomMark(date = "2026-06-01"), SymptomMark(date = "2026-06-01")))
        }
    }

    @Test
    fun `diary seeds with id 0 each take the next id, and a second self entry on a date fails`() {
        val diary = FakeDiaryEntryRepository(entries = listOf(DiaryEntry(date = "2026-06-01"), DiaryEntry(date = "2026-06-02")))

        assertEquals(listOf(1L, 2L), diary.entries.map { it.id })
        assertThrows(SQLiteConstraintException::class.java) {
            FakeDiaryEntryRepository(entries = listOf(DiaryEntry(date = "2026-06-01"), DiaryEntry(date = "2026-06-01")))
        }
    }
}
