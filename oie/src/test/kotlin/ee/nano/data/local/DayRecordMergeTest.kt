package ee.nano.data.local

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiarySymptom
import org.junit.Assert.assertEquals
import org.junit.Test

class DayRecordMergeTest {

    @Test
    fun `notes keep each distinct non-blank line once in the given order`() {
        assertEquals("a\nb", DayRecordMerge.notes(listOf(" a ", "", "b", "a", "  ")))
        assertEquals("", DayRecordMerge.notes(listOf("", " ")))
        assertEquals("folding a merged note again adds nothing", "a\nb", DayRecordMerge.notes(listOf("a\nb", "a")))
    }

    @Test
    fun `not rated is lower than any rating`() {
        assertEquals(2, DayRecordMerge.severity(null, 2))
        assertEquals(4, DayRecordMerge.severity(4, 2))
        assertEquals(null, DayRecordMerge.severity(null, null))
    }

    @Test
    fun `symptoms fold to one per symptom on the survivor with the highest feeling`() {
        val merged = DayRecordMerge.symptoms(
            listOf(DiarySymptom(1, 5, 2), DiarySymptom(2, 5, null), DiarySymptom(2, 6, null), DiarySymptom(3, 5, 4)),
            survivorId = 1
        )
        assertEquals(listOf(DiarySymptom(1, 5, 4), DiarySymptom(1, 6, null)), merged)
    }

    @Test
    fun `allergens fold by name and category keeping the highest severity`() {
        val merged = DayRecordMerge.allergens(
            listOf(
                AllergenEntry(id = 1, diaryEntryId = 1, name = "Kask", category = AllergenCategory.FOOD, severity = 2),
                AllergenEntry(id = 2, diaryEntryId = 2, name = "Kask ", category = AllergenCategory.FOOD, severity = 4),
                AllergenEntry(id = 3, diaryEntryId = 2, name = "Kass", category = AllergenCategory.ANIMAL, severity = 1)
            ),
            survivorId = 1
        )
        assertEquals(listOf(2L to 4, 3L to 1), merged.map { it.id to it.severity })
        assertEquals(setOf(1L), merged.map { it.diaryEntryId }.toSet())
    }
}
