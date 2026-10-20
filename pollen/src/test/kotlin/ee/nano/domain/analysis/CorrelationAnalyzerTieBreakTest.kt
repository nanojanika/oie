package ee.nano.domain.analysis

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.SymptomRecord
import org.junit.Assert.assertEquals
import org.junit.Test

class CorrelationAnalyzerTieBreakTest {

    private val day = "2026-06-01"

    @Test
    fun `indicators tied on every score key are ordered by indicator id`() {
        val result = analyze(
            entries = listOf(DiaryEntry(id = 1, date = day, stationId = PollenStation.TALLINN.id)),
            diarySymptoms = listOf(DiarySymptom(1, SNEEZING_ID, 3)),
            symptoms = listOf(SymptomRecord(id = SNEEZING_ID, nameEt = "Aevastamine", icon = "🤧")),
            marks = listOf(DatedStation(day, PollenStation.TALLINN)),
            readings = listOf(reading(PollenIndicator.GRASS.id), reading(PollenIndicator.BIRCH.id)),
        )

        val expected = listOf(PollenIndicator.BIRCH.id, PollenIndicator.GRASS.id)
        assertEquals(expected, result.markedDayCorrelations.map { it.indicatorId })
        assertEquals(expected, result.allergyImpacts.map { it.indicatorId })
    }

    @Test
    fun `symptoms tied on count are ordered by name, then id`() {
        val result = analyze(
            entries = listOf(DiaryEntry(id = 1, date = day, stationId = PollenStation.TALLINN.id)),
            diarySymptoms = listOf(DiarySymptom(1, 30L, 3), DiarySymptom(1, 20L, 3), DiarySymptom(1, 10L, 3)),
            symptoms = listOf(
                SymptomRecord(id = 30L, nameEt = "Sügelus", icon = "👁️"),
                SymptomRecord(id = 20L, nameEt = "Aevastamine", icon = "🤧"),
                SymptomRecord(id = 10L, nameEt = "Aevastamine", icon = "🤧"),
            ),
            readings = listOf(reading(PollenIndicator.BIRCH.id)),
        )

        val expected = listOf(10L, 20L, 30L)
        val impact = result.allergyImpacts.single { it.indicatorId == PollenIndicator.BIRCH.id }
        assertEquals("SymptomDayCount", expected, impact.symptomFrequencies.map { it.symptom.id })
        assertEquals("SymptomFrequency", expected, result.symptomFrequency.map { it.symptom.id })
    }

    @Test
    fun `allergens tied on count are ordered by name, then category`() {
        val result = analyze(
            entries = listOf(DiaryEntry(id = 1, date = day, stationId = PollenStation.TALLINN.id)),
            allergens = listOf(
                AllergenEntry(id = 1, diaryEntryId = 1, name = "Tolm", category = AllergenCategory.DUST),
                AllergenEntry(id = 2, diaryEntryId = 1, name = "Kass", category = AllergenCategory.OTHER),
                AllergenEntry(id = 3, diaryEntryId = 1, name = "Kass", category = AllergenCategory.ANIMAL),
            ),
            readings = listOf(reading(PollenIndicator.BIRCH.id)),
        )

        assertEquals(
            listOf(
                AllergenCount("Kass", AllergenCategory.ANIMAL, 1),
                AllergenCount("Kass", AllergenCategory.OTHER, 1),
                AllergenCount("Tolm", AllergenCategory.DUST, 1),
            ),
            result.allergenFrequency
        )
    }

    private fun analyze(
        entries: List<DiaryEntry>,
        diarySymptoms: List<DiarySymptom> = emptyList(),
        symptoms: List<SymptomRecord> = emptyList(),
        allergens: List<AllergenEntry> = emptyList(),
        marks: List<DatedStation> = emptyList(),
        readings: List<PollenMeasurement>,
    ): CorrelationResult = CorrelationAnalyzer.analyze(
        entries = entries,
        symptomMarks = marks,
        allDiarySymptoms = diarySymptoms,
        symptoms = symptoms,
        allergens = allergens,
        pollenByStation = mapOf(PollenStation.TALLINN to readings),
        startIso = day,
        endIso = day,
    )

    private fun reading(indicatorId: Int) = PollenMeasurement(
        measured = "${day}T10:00:00Z",
        value = "5",
        station = PollenStation.TALLINN.id,
        indicator = indicatorId,
    )

    private companion object {
        const val SNEEZING_ID = 101L
    }
}
