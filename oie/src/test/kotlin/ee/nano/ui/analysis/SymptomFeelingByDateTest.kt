package ee.nano.ui.analysis

import ee.nano.domain.usecase.symptomFeelingByDate
import ee.nano.domain.model.DiarySymptom
import ee.nano.ui.theme.MedicationDistinctColors
import ee.nano.ui.theme.SeverityHigh
import ee.nano.ui.theme.SeverityLow
import ee.nano.ui.theme.SeverityModerate
import ee.nano.ui.theme.SeverityNone
import ee.nano.ui.theme.SeverityVeryHigh
import ee.nano.ui.theme.SymptomFeelingColors
import ee.nano.ui.theme.symptomFeelingColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SymptomFeelingByDateTest {

    private val sneeze = 1L
    private val eyes = 2L
    private val day = "2026-05-10"

    private fun symptom(id: Long, feeling: Int?, entryId: Long = 10L) = DiarySymptom(entryId, id, feeling)

    @Test
    fun `highest feeling of the day wins across symptoms`() {
        val result = symptomFeelingByDate(listOf(mapOf(day to listOf(symptom(sneeze, 2), symptom(eyes, 4)))), emptySet())
        assertEquals(mapOf(day to 4), result)
    }

    @Test
    fun `highest feeling wins across entries and sources`() {
        val local = mapOf(day to listOf(symptom(sneeze, 3, entryId = 1)))
        val remote = mapOf(day to listOf(symptom(sneeze, 5, entryId = 2)))
        assertEquals(mapOf(day to 5), symptomFeelingByDate(listOf(local, remote), emptySet()))
    }

    @Test
    fun `only monitored symptoms count`() {
        val data = listOf(mapOf(day to listOf(symptom(sneeze, 5), symptom(eyes, 2))))
        assertEquals(mapOf(day to 2), symptomFeelingByDate(data, setOf(eyes)))
    }

    @Test
    fun `marked-day-only monitoring gives no feeling values`() {
        val data = listOf(mapOf(day to listOf(symptom(sneeze, 4))))
        assertTrue(symptomFeelingByDate(data, setOf(-1L)).isEmpty())
    }

    @Test
    fun `an unrated symptom is not a feeling`() {
        val data = listOf(mapOf(day to listOf(symptom(sneeze, null))))
        assertTrue(symptomFeelingByDate(data, emptySet()).isEmpty())
        val mixed = listOf(mapOf(day to listOf(symptom(sneeze, null), symptom(eyes, 3))))
        assertEquals(mapOf(day to 3), symptomFeelingByDate(mixed, emptySet()))
    }

    @Test
    fun `a severity outside the scale is not a feeling`() {
        val data = listOf(mapOf(day to listOf(symptom(sneeze, 7))))
        assertTrue(symptomFeelingByDate(data, emptySet()).isEmpty())
        val mixed = listOf(mapOf(day to listOf(symptom(sneeze, 7), symptom(eyes, 2))))
        assertEquals(mapOf(day to 2), symptomFeelingByDate(mixed, emptySet()))
    }

    @Test
    fun `day without symptoms has no value`() {
        assertTrue(symptomFeelingByDate(listOf(mapOf(day to emptyList())), emptySet()).isEmpty())
    }

    @Test
    fun `feeling colours are five distinct steps and never a pollen level or medication colour`() {
        assertEquals(5, SymptomFeelingColors.distinct().size)
        val taken = setOf(SeverityNone, SeverityLow, SeverityModerate, SeverityHigh, SeverityVeryHigh) +
            MedicationDistinctColors
        (1..5).forEach { assertFalse(symptomFeelingColor(it) in taken) }
        assertEquals(SymptomFeelingColors.first(), symptomFeelingColor(0))
        assertEquals(SymptomFeelingColors.last(), symptomFeelingColor(9))
    }
}
