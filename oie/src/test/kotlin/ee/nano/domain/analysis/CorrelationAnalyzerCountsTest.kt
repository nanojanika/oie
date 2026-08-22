package ee.nano.domain.analysis

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.SymptomRecord
import org.junit.Assert.assertEquals
import org.junit.Test

class CorrelationAnalyzerCountsTest {

    @Test
    fun `verify symptom and oie occurrence counts with medication breakdown`() {
        val sneezing = SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧")
        
        val entries = listOf(
            DiaryEntry(id = 1, date = "2026-06-01"),
            DiaryEntry(id = 2, date = "2026-06-02"),
            DiaryEntry(id = 3, date = "2026-06-03"),
            DiaryEntry(id = 4, date = "2026-06-04")
        )
        
        val diarySymptoms = listOf(
            DiarySymptom(diaryEntryId = 1, symptomId = 1, severity = 3),
            DiarySymptom(diaryEntryId = 2, symptomId = 1, severity = 3)
        )
        
        val medicationPeriods = listOf(
            MedicationPeriodDisplay(
                medicationName = "Zyrtec",
                category = MedicationCategory.ANTIHISTAMINE,
                startDate = "2026-06-01",
                endDate = "2026-06-01",
                status = MedicationStatus.ACTIVE
            ),
            MedicationPeriodDisplay(
                medicationName = "Nasonex",
                category = MedicationCategory.NASAL_SPRAY,
                startDate = "2026-06-03",
                endDate = "2026-06-03",
                status = MedicationStatus.ACTIVE
            )
        )
        
        val oieMeasurements = listOf(
            measured("2026-06-01T10:00:00Z", "100", OieIndicator.BIRCH.id),
            measured("2026-06-02T10:00:00Z", "100", OieIndicator.BIRCH.id),
            measured("2026-06-01T10:00:00Z", "50", OieIndicator.GRASS.id),
            measured("2026-06-02T10:00:00Z", "0", OieIndicator.GRASS.id)
        )
        
        val result = CorrelationAnalyzer.analyze(
            entries = entries,
            allDiarySymptoms = diarySymptoms,
            symptoms = listOf(sneezing),
            allergens = emptyList(),
            oieMeasurements = oieMeasurements,
            medicationPeriods = medicationPeriods,
            startIso = "2026-06-01",
            endIso = "2026-06-04"
        )
        
        val summary = result.allergySymptomOieValues.first { it.symptom.id == 1L }
        assertEquals("Total symptom count", 2, summary.totalCount)
        assertEquals("Medicated symptom count", 1, summary.medicatedCount)
        assertEquals("Non-medicated symptom count", 1, summary.nonMedicatedCount)
        
        val birch = summary.oieValues.first { it.indicator == OieIndicator.BIRCH }
        assertEquals("Birch total count on symptom", 2, birch.totalCount)
        assertEquals("Birch medicated count on symptom", 1, birch.medicatedCount)
        assertEquals("Birch non-medicated count on symptom", 1, birch.nonMedicatedCount)
        
        val grass = summary.oieValues.first { it.indicator == OieIndicator.GRASS }
        assertEquals("Grass total count on symptom", 1, grass.totalCount)
        assertEquals("Grass medicated count on symptom", 1, grass.medicatedCount)
        assertEquals("Grass non-medicated count on symptom", 0, grass.nonMedicatedCount)
        val freq = result.symptomFrequency.first { it.symptom.id == 1L }
        assertEquals("Total symptom count in frequency", 2, freq.totalCount)
        assertEquals("Medicated symptom count in frequency", 1, freq.medicatedCount)
        assertEquals("Non-medicated symptom count in frequency", 1, freq.nonMedicatedCount)
    }

    @Test
    fun `verify wellbeing occurrence counts with medication breakdown`() {
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = "2026-06-01"),
                DiaryEntry(id = 2, date = "2026-06-02")
            ),
            symptomMarks = listOf("2026-06-01", "2026-06-02"),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            oieMeasurements = listOf(
                measured("2026-06-01T10:00:00Z", "10", OieIndicator.BIRCH.id),
                measured("2026-06-02T10:00:00Z", "10", OieIndicator.BIRCH.id)
            ),
            medicationPeriods = listOf(
                MedicationPeriodDisplay(
                    medicationName = "Zyrtec",
                    category = MedicationCategory.ANTIHISTAMINE,
                    startDate = "2026-06-01",
                    endDate = "2026-06-01",
                    status = MedicationStatus.ACTIVE
                )
            ),
            startIso = "2026-06-01",
            endIso = "2026-06-02"
        )
        
        assertEquals(2, result.wellbeingCount)
        assertEquals(1, result.wellbeingMedicatedCount)
        assertEquals(1, result.wellbeingNonMedicatedCount)
        
        val birch = result.wellbeingOieValues.first { it.indicator == OieIndicator.BIRCH }
        assertEquals(2, birch.totalCount)
        assertEquals(1, birch.medicatedCount)
        assertEquals(1, birch.nonMedicatedCount)
        val freq = result.symptomFrequency.first { it.symptom.id == 1L }
        assertEquals("Total symptom count in frequency", 2, freq.totalCount)
        assertEquals("Medicated symptom count in frequency", 1, freq.medicatedCount)
        assertEquals("Non-medicated symptom count in frequency", 1, freq.nonMedicatedCount)
    }

    private fun measured(dateTime: String, value: String, indicatorId: Int): OieMeasurement =
        OieMeasurement(
            measured = dateTime,
            value = value,
            station = 23,
            indicator = indicatorId,
            isForecast = false
        )
}
