package ee.nano.domain.analysis

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.SymptomRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CorrelationAnalyzerDayCountingTest {

    private val birch = PollenIndicator.BIRCH.id
    private val grass = PollenIndicator.GRASS.id
    private val day = "2026-06-01"

    @Test
    fun `two cities marked on one date are one marked day and the ratio stays at 100 percent`() {
        val result = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = listOf(DatedStation(day, PollenStation.TARTU), DatedStation(day, PollenStation.TALLINN)),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenByStation = mapOf(
                PollenStation.TARTU to listOf(reading(day, "80", birch, PollenStation.TARTU)),
                PollenStation.TALLINN to listOf(reading(day, "30", birch, PollenStation.TALLINN))
            ),
            startIso = day,
            endIso = day
        )

        assertEquals(1, result.markedDayCount)
        val summary = result.markedDayPollenValues.single { it.indicator == PollenIndicator.BIRCH }
        assertEquals(1, summary.totalCount)
        assertEquals(1, summary.exposedCount)
        assertTrue(summary.totalCount <= summary.exposedCount)
        assertEquals(80f, summary.averageValue, absoluteTolerance = 0.001f, message = "the day's value is its highest own-city value")

        val correlation = result.markedDayCorrelations.single { it.indicatorId == birch }
        assertEquals(1, correlation.overlapCount)
        assertEquals(80f, correlation.markedDayAvg, absoluteTolerance = 0.001f)
    }

    @Test
    fun `two cities with entries on one date are one allergy day and one symptom day`() {
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = day, stationId = PollenStation.TARTU.id),
                DiaryEntry(id = 2, date = day, stationId = PollenStation.TALLINN.id)
            ),
            allDiarySymptoms = listOf(DiarySymptom(1, SNEEZING, 3), DiarySymptom(2, SNEEZING, 4)),
            symptoms = listOf(sneezing),
            allergens = emptyList(),
            pollenByStation = mapOf(
                PollenStation.TARTU to listOf(reading(day, "80", birch, PollenStation.TARTU)),
                PollenStation.TALLINN to listOf(reading(day, "30", birch, PollenStation.TALLINN))
            ),
            startIso = day,
            endIso = day
        )

        val impact = result.allergyImpacts.single { it.indicatorId == birch }
        assertEquals(1, impact.overlapCount)
        assertEquals(mapOf(SNEEZING to 1), impact.symptomFrequencies.associate { (s, c) -> s.id to c })

        val perSymptom = result.allergySymptomPollenValues.single { it.symptom.id == SNEEZING }
        assertEquals(1, perSymptom.totalCount)
        val birchValue = perSymptom.pollenValues.single { it.indicator == PollenIndicator.BIRCH }
        assertEquals(1, birchValue.totalCount)
        assertTrue(birchValue.totalCount <= birchValue.exposedCount)

        assertEquals(1, result.symptomFrequency.single { it.symptom.id == SNEEZING }.totalCount)
    }

    @Test
    fun `several entries in one city and date unite their symptoms`() {
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = day, stationId = PollenStation.TARTU.id),
                DiaryEntry(id = 2, date = day, stationId = PollenStation.TARTU.id)
            ),
            allDiarySymptoms = listOf(
                DiarySymptom(1, SNEEZING, 2),
                DiarySymptom(2, ITCHING, 3),
                DiarySymptom(2, SNEEZING, 5)
            ),
            symptoms = listOf(sneezing, itching),
            allergens = emptyList(),
            pollenByStation = mapOf(PollenStation.TARTU to listOf(reading(day, "80", birch, PollenStation.TARTU))),
            startIso = day,
            endIso = day
        )

        val frequencies = result.allergyImpacts.single { it.indicatorId == birch }
            .symptomFrequencies.associate { (s, c) -> s.id to c }
        assertEquals(mapOf(SNEEZING to 1, ITCHING to 1), frequencies)
    }

    @Test
    fun `a same-date entry without pollen in its own city credits no symptom`() {
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = day, stationId = PollenStation.TARTU.id),
                DiaryEntry(id = 2, date = day, stationId = PollenStation.TALLINN.id)
            ),
            allDiarySymptoms = listOf(DiarySymptom(1, SNEEZING, 3), DiarySymptom(2, ITCHING, 3)),
            symptoms = listOf(sneezing, itching),
            allergens = emptyList(),
            pollenByStation = mapOf(
                PollenStation.TARTU to listOf(reading(day, "80", birch, PollenStation.TARTU)),
                PollenStation.TALLINN to listOf(reading(day, "0", birch, PollenStation.TALLINN))
            ),
            startIso = day,
            endIso = day
        )

        val impact = result.allergyImpacts.single { it.indicatorId == birch }
        assertEquals(1, impact.overlapCount)
        assertEquals(80f, impact.markedDayAvg, absoluteTolerance = 0.001f, message = "the day's value is its highest own-city value")
        assertEquals(mapOf(SNEEZING to 1), impact.symptomFrequencies.associate { (s, c) -> s.id to c })
    }

    @Test
    fun `a sibling entry whose only symptom is not rated still adds that symptom`() {
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = day, stationId = PollenStation.TARTU.id),
                DiaryEntry(id = 2, date = day, stationId = PollenStation.TARTU.id)
            ),
            allDiarySymptoms = listOf(DiarySymptom(1, SNEEZING, 3), DiarySymptom(2, ITCHING, null)),
            symptoms = listOf(sneezing, itching),
            allergens = emptyList(),
            pollenByStation = mapOf(PollenStation.TARTU to listOf(reading(day, "80", birch, PollenStation.TARTU))),
            startIso = day,
            endIso = day
        )

        val impact = result.allergyImpacts.single { it.indicatorId == birch }
        assertEquals(mapOf(SNEEZING to 1, ITCHING to 1), impact.symptomFrequencies.associate { (s, c) -> s.id to c })
    }

    @Test
    fun `a sibling entry with no symptoms or allergens in the same city and date adds no symptoms`() {
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = day, stationId = PollenStation.TARTU.id),
                DiaryEntry(id = 2, date = day, stationId = PollenStation.TARTU.id)
            ),
            allDiarySymptoms = listOf(DiarySymptom(1, SNEEZING, 3)),
            symptoms = listOf(sneezing, itching),
            allergens = emptyList(),
            pollenByStation = mapOf(PollenStation.TARTU to listOf(reading(day, "80", birch, PollenStation.TARTU))),
            startIso = day,
            endIso = day
        )

        val impact = result.allergyImpacts.single { it.indicatorId == birch }
        assertEquals(mapOf(SNEEZING to 1), impact.symptomFrequencies.associate { (s, c) -> s.id to c })
    }

    @Test
    fun `a non-finite reading in one city does not spoil the other city's value on that date`() {
        val result = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = listOf(DatedStation(day, PollenStation.TARTU), DatedStation(day, PollenStation.TALLINN)),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenByStation = mapOf(
                PollenStation.TARTU to listOf(reading(day, "NaN", birch, PollenStation.TARTU)),
                PollenStation.TALLINN to listOf(reading(day, "80", birch, PollenStation.TALLINN))
            ),
            startIso = day,
            endIso = day
        )

        val correlation = result.markedDayCorrelations.single { it.indicatorId == birch }
        assertEquals(1, correlation.overlapCount)
        assertEquals(80f, correlation.markedDayAvg, absoluteTolerance = 0.001f)
    }

    @Test
    fun `tied dominant triggers compare bands per species - not raw values`() {
        val result = markedDayWith(grassValue = "40", birchValue = "50")

        assertEquals(listOf(PollenIndicator.BIRCH, PollenIndicator.GRASS), result.dominantTriggers)
    }

    @Test
    fun `tied dominant triggers in one band fall back to taxonomy order`() {
        val result = markedDayWith(grassValue = "5", birchValue = "5")

        assertEquals(listOf(PollenIndicator.BIRCH, PollenIndicator.GRASS), result.dominantTriggers)
    }

    @Test
    fun `a lower band beats taxonomy order`() {
        val result = markedDayWith(grassValue = "5", birchValue = "50")

        assertEquals(listOf(PollenIndicator.GRASS, PollenIndicator.BIRCH), result.dominantTriggers)
    }

    @Test
    fun `a trigger's band is the card's positive-day average - not the average over all marked days`() {
        val second = "2026-06-02"
        val result = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = listOf(DatedStation(day, PollenStation.TALLINN), DatedStation(second, PollenStation.TALLINN)),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenByStation = mapOf(
                PollenStation.TALLINN to listOf(
                    reading(day, "0", grass, PollenStation.TALLINN),
                    reading(day, "0", birch, PollenStation.TALLINN),
                    reading(second, "20", grass, PollenStation.TALLINN),
                    reading(second, "150", birch, PollenStation.TALLINN)
                )
            ),
            startIso = day,
            endIso = second
        )

        assertEquals(listOf(PollenIndicator.GRASS, PollenIndicator.BIRCH), result.dominantTriggers)
        assertEquals(
            result.markedDayPollenValues.map { it.indicator },
            result.dominantTriggers
        )
    }

    @Test
    fun `a date-time entry is the app day it falls on in the symptom cards as in the allergy days`() {
        val once = MedicationPeriodDisplay(
            medicationName = "Once",
            category = MedicationCategory.ANTIHISTAMINE,
            startDate = day,
            endDate = day,
            status = MedicationStatus.ACTIVE,
            isCustom = false
        )
        val result = CorrelationAnalyzer.analyze(
            entries = listOf(
                DiaryEntry(id = 1, date = "2026-05-31T21:30:00Z", stationId = PollenStation.TALLINN.id),
                DiaryEntry(id = 2, date = day, stationId = PollenStation.TALLINN.id)
            ),
            allDiarySymptoms = listOf(
                DiarySymptom(diaryEntryId = 1, symptomId = SNEEZING, severity = 3),
                DiarySymptom(diaryEntryId = 2, symptomId = SNEEZING, severity = 2)
            ),
            symptoms = listOf(sneezing),
            allergens = emptyList(),
            pollenByStation = mapOf(PollenStation.TALLINN to listOf(reading(day, "80", birch, PollenStation.TALLINN))),
            medicationPeriods = listOf(once),
            startIso = "2026-05-31",
            endIso = day
        )

        val card = result.allergySymptomPollenValues.single { it.symptom.id == SNEEZING }
        assertEquals(1, card.totalCount, "one symptom day")
        assertEquals(1, card.medicatedCount, "on the medicated day")
        assertEquals(1, card.pollenValues.single { it.indicator == PollenIndicator.BIRCH }.totalCount, "scored against that day's air")
        val frequency = result.symptomFrequency.single { it.symptom.id == SNEEZING }
        assertEquals(1, frequency.totalCount, "one frequency day")
        assertEquals(1, frequency.medicatedCount, "frequency on the medicated day")
    }

    @Test
    fun `total medication days follow the schedule - like the medicated days`() {
        val weekly = MedicationPeriodDisplay(
            medicationName = "Weekly",
            category = MedicationCategory.ANTIHISTAMINE,
            startDate = "2026-06-01",
            endDate = "2026-06-14",
            status = MedicationStatus.ACTIVE,
            reminderType = ReminderType.WEEKLY,
            isCustom = false
        )
        val result = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = listOf(DatedStation("2026-06-01", PollenStation.TALLINN), DatedStation("2026-06-02", PollenStation.TALLINN)),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenByStation = emptyMap(),
            medicationPeriods = listOf(weekly),
            startIso = "2026-06-01",
            endIso = "2026-06-14"
        )

        assertEquals(2, result.totalMedicationDays)
        assertEquals(1, result.markedDayMedicatedCount)
        assertEquals(1, result.markedDayNonMedicatedCount)
    }

    @Test
    fun `a day whose only record sits in an unretrieved city is a marked day but not scored`() {
        val result = CorrelationAnalyzer.analyze(
            entries = emptyList(),
            symptomMarks = listOf(DatedStation(day, PollenStation.JOHVI)),
            allDiarySymptoms = emptyList(),
            symptoms = emptyList(),
            allergens = emptyList(),
            pollenByStation = mapOf(PollenStation.TALLINN to listOf(reading(day, "80", birch, PollenStation.TALLINN))),
            startIso = day,
            endIso = day
        )

        assertEquals(1, result.markedDayCount)
        assertEquals(0, result.markedDayCorrelations.single { it.indicatorId == birch }.overlapCount)
        assertTrue(result.markedDayPollenValues.isEmpty())
    }

    private fun markedDayWith(grassValue: String, birchValue: String) = CorrelationAnalyzer.analyze(
        entries = emptyList(),
        symptomMarks = listOf(DatedStation(day, PollenStation.TALLINN)),
        allDiarySymptoms = emptyList(),
        symptoms = emptyList(),
        allergens = emptyList(),
        pollenByStation = mapOf(
            PollenStation.TALLINN to listOf(
                reading(day, grassValue, grass, PollenStation.TALLINN),
                reading(day, birchValue, birch, PollenStation.TALLINN)
            )
        ),
        startIso = day,
        endIso = day
    )

    private val sneezing = SymptomRecord(id = SNEEZING, nameEt = "Aevastamine", icon = "🤧")
    private val itching = SymptomRecord(id = ITCHING, nameEt = "Sügelus", icon = "👁️")

    private companion object {
        const val SNEEZING = 101L
        const val ITCHING = 102L
    }

    private fun reading(date: String, value: String, indicatorId: Int, station: PollenStation) =
        PollenMeasurement(
            measured = "${date}T10:00:00Z",
            value = value,
            station = station.id,
            indicator = indicatorId
        )
}
