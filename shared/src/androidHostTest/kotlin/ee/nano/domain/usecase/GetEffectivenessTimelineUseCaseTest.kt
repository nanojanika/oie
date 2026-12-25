package ee.nano.domain.usecase

import ee.nano.testsupport.invoke
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.*
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IPollenRepository
import io.mockk.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

class GetEffectivenessTimelineUseCaseTest {

    private val pollenRepository = mockk<IPollenRepository>()
    private val evidenceRepository = mockk<IEffectivenessEvidenceRepository>()

    private lateinit var useCase: GetEffectivenessTimelineUseCase

    @BeforeTest
    fun setup() {
        useCase = GetEffectivenessTimelineUseCase(pollenRepository, evidenceRepository)
    }

    private fun mockEvidence(
        entries: List<DiaryEntry> = emptyList(),
        marks: List<SymptomMark> = emptyList(),
        courses: List<MedicationEntry> = emptyList()
    ) {
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns Result.Success(
            EffectivenessEvidence(
                diaryEntries = entries,
                symptomMarks = marks,
                diarySymptoms = entries.map { DiarySymptom(diaryEntryId = it.id, symptomId = 1, severity = 3) },
                medicationEntries = courses,
                symptomRecords = emptyList(),
                medicationRecords = if (courses.isEmpty()) emptyList() else listOf(ZYRTEC)
            )
        )
    }

    private fun zyrtec(start: String, end: String?, id: Long = 1, intervalDays: Int = 1) =
        MedicationEntry(id = id, medicationId = ZYRTEC.id, startDate = start, endDate = end, reminderIntervalDays = intervalDays)

    @Test
    fun `returns aggregated data for each day in range`() = runTest {
        val start = "2026-06-01"
        val end = "2026-06-03"
        
        coEvery { pollenRepository.getPollenData(any(), any()) } returns listOf(
            PollenMeasurement(measured = "2026-06-01 10:00:00", value = "105.0", station = 1, indicator = PollenIndicator.BIRCH.id)
        )
        mockEvidence(
            marks = listOf(SymptomMark(date = "2026-06-02")),
            courses = listOf(zyrtec("2026-06-03", "2026-06-03"))
        )

        val result = useCase(start, end, PersonTarget.Self)

        assertTrue(result is Result.Success)
        val analysis = result.data
        val data = analysis.timeline
        assertEquals(3, data.size)
        
        assertEquals("2026-06-01", data[0].date)
        assertEquals(PollenIndicator.BIRCH, data[0].dominantPollen)
        assertEquals(PollenSeverity.HIGH, data[0].pollenSeverity)
        
        assertEquals("2026-06-02", data[1].date)
        assertTrue(data[1].hasMarkedDay)
        assertFalse(data[1].hasSymptoms, "Marked day alone is no longer a Recorded Symptom Day")
        
        assertEquals("2026-06-03", data[2].date)
        assertTrue(data[2].isMedicationDay)
    }

    @Test
    fun `tie-breaks multiple pollens with Tree over Grass`() = runTest {
        val date = "2026-06-01"
        
        coEvery { pollenRepository.getPollenData(any(), any()) } returns listOf(
            PollenMeasurement(measured = "$date 10:00:00", value = "10.0", station = 1, indicator = PollenIndicator.GRASS.id),
            PollenMeasurement(measured = "$date 10:00:00", value = "10.0", station = 1, indicator = PollenIndicator.BIRCH.id)
        )
        mockEvidence()

        val result = useCase(date, date, PersonTarget.Self)
        
        val analysis = (result as Result.Success).data
        val data = analysis.timeline[0]
        assertEquals(PollenIndicator.BIRCH, data.dominantPollen)
    }

    @Test
    fun `preserves date continuity for empty days`() = runTest {
        val start = "2026-06-01"
        val end = "2026-06-05"
        
        coEvery { pollenRepository.getPollenData(any(), any()) } returns emptyList()
        mockEvidence()

        val result = useCase(start, end, PersonTarget.Self)
        
        val analysis = (result as Result.Success).data
        val data = analysis.timeline
        assertEquals(5, data.size)
        data.forEach { day ->
            assertEquals(PollenSeverity.NONE, day.pollenSeverity)
            assertEquals(false, day.hasSymptoms)
            assertEquals(false, day.isMedicationDay)
        }
    }

    @Test
    fun `aggregates cohort evidence with the one-day exposure threshold`() = runTest {
        val start = "2026-06-01"
        val end = "2026-06-10"
        
        val measurements = (1..10).map { i ->
            PollenMeasurement(
                measured = "2026-06-%02d".format(i),
                value = "10.0",
                station = 1,
                indicator = PollenIndicator.BIRCH.id
            )
        }
        
        val entries = (1..2).map { i -> DiaryEntry(id = i.toLong(), date = "2026-06-%02d".format(i), overallSeverity = 3) }
        
        val nonMedEntries = (5..7).map { i -> DiaryEntry(id = i.toLong(), date = "2026-06-%02d".format(i), overallSeverity = 3) }
        
        coEvery { pollenRepository.getPollenData(any(), any()) } returns measurements
        mockEvidence(entries = (entries + nonMedEntries), courses = listOf(zyrtec("2026-06-01", "2026-06-04")))

        val result = useCase(start, end, PersonTarget.Self)
        assertTrue(result is Result.Success)
        val analysis = result.data

        val birchComparison = analysis.pollenComparisons.find { it.indicator == PollenIndicator.BIRCH }
        assertNotNull(birchComparison)

        val evidence = birchComparison.evidence
        assertTrue(evidence.hasExposure)
        val comparable = evidence as ComparisonEvidence.Comparable
        
        assertEquals(2, comparable.medicationStats.numerator)
        assertEquals(4, comparable.medicationStats.denominator)
        assertEquals(0.5f, comparable.medicationStats.rate, absoluteTolerance = 0.001f)
        assertEquals(setOf("2026-06-01", "2026-06-02", "2026-06-03", "2026-06-04"), comparable.medicationStats.exposedDates)
        assertEquals(setOf("2026-06-01", "2026-06-02"), comparable.medicationStats.overlapDates)
        
        assertEquals(3, comparable.nonMedicationStats.numerator)
        assertEquals(6, comparable.nonMedicationStats.denominator)
        assertEquals(0.5f, comparable.nonMedicationStats.rate, absoluteTolerance = 0.001f)
        assertEquals((5..10).map { "2026-06-%02d".format(it) }.toSet(), comparable.nonMedicationStats.exposedDates)
        assertEquals((5..7).map { "2026-06-%02d".format(it) }.toSet(), comparable.nonMedicationStats.overlapDates)
    }

    @Test
    fun `calculates marked day and symptom counts separately`() = runTest {
        val start = "2026-06-01"
        val end = "2026-06-05"
        
        coEvery { pollenRepository.getPollenData(any(), any()) } returns listOf(
            PollenMeasurement(measured = "2026-06-01", value = "10.0", station = 1, indicator = PollenIndicator.BIRCH.id),
            PollenMeasurement(measured = "2026-06-02", value = "10.0", station = 1, indicator = PollenIndicator.BIRCH.id),
            PollenMeasurement(measured = "2026-06-03", value = "10.0", station = 1, indicator = PollenIndicator.BIRCH.id)
        )
        
        mockEvidence(
            marks = listOf(SymptomMark(date = "2026-06-01"), SymptomMark(date = "2026-06-03")),
            entries = listOf(
                DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 3),
                DiaryEntry(id = 2, date = "2026-06-02", overallSeverity = 3),
                DiaryEntry(id = 3, date = "2026-06-03", overallSeverity = 3)
            )
        )
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns Result.Success(
            EffectivenessEvidence(
                diaryEntries = listOf(
                    DiaryEntry(id = 1, date = "2026-06-01", overallSeverity = 3),
                    DiaryEntry(id = 2, date = "2026-06-02", overallSeverity = 3),
                    DiaryEntry(id = 3, date = "2026-06-03", overallSeverity = 3)
                ),
                symptomMarks = listOf(SymptomMark(date = "2026-06-01"), SymptomMark(date = "2026-06-03")),
                diarySymptoms = listOf(
                    DiarySymptom(diaryEntryId = 2, symptomId = 1, severity = 3),
                    DiarySymptom(diaryEntryId = 3, symptomId = 1, severity = 3)
                ),
                medicationEntries = emptyList(),
                symptomRecords = listOf(SymptomRecord(id = 1, nameEt = "Nohu", icon = "👃")),
                medicationRecords = emptyList()
            )
        )

        val analysis = (useCase(start, end, PersonTarget.Self) as Result.Success).data
        val birch = analysis.pollenComparisons.first { it.indicator == PollenIndicator.BIRCH }.evidence.nonMedicationStats
        
        assertEquals(2, birch.numerator, "the entry without a symptom on 1 June is not a symptom day")
        assertEquals(2, birch.markedDayCount)
        assertEquals(2, birch.symptomCount)
        assertEquals(10f, birch.pollenAvg, absoluteTolerance = 0.001f)
    }

    @Test
    fun `preserves non-dominant pollen as exposure and supporting comparison date`() = runTest {
        val date = "2026-06-01"
        coEvery { pollenRepository.getPollenData(any(), any()) } returns listOf(
            PollenMeasurement(measured = date, value = "20.0", station = 1, indicator = PollenIndicator.BIRCH.id),
            PollenMeasurement(measured = date, value = "5.0", station = 1, indicator = PollenIndicator.GRASS.id)
        )
        mockEvidence(entries = listOf(DiaryEntry(date = date, overallSeverity = 3)))

        val analysis = (useCase(date, date, PersonTarget.Self) as Result.Success).data

        assertEquals(PollenIndicator.BIRCH, analysis.timeline.single().dominantPollen)
        assertEquals(
            mapOf(PollenIndicator.BIRCH to 20f, PollenIndicator.GRASS to 5f),
            analysis.timeline.single().pollenMeasurements
        )
        val grassStats = analysis.pollenComparisons.single { it.indicator == PollenIndicator.GRASS }
            .evidence.nonMedicationStats
        assertEquals(setOf(date), grassStats.exposedDates)
        assertEquals(setOf(date), grassStats.overlapDates)
    }

    @Test
    fun `uses positive finite duplicate measurement regardless of source order`() = runTest {
        val date = "2026-06-01"
        coEvery { pollenRepository.getPollenData(any(), any()) } returns listOf(
            PollenMeasurement(measured = date, value = "0", station = 1, indicator = PollenIndicator.GRASS.id),
            PollenMeasurement(measured = date, value = "invalid", station = 1, indicator = PollenIndicator.GRASS.id),
            PollenMeasurement(measured = date, value = "5.0", station = 1, indicator = PollenIndicator.GRASS.id),
            PollenMeasurement(measured = date, value = "Infinity", station = 1, indicator = PollenIndicator.GRASS.id)
        )
        mockEvidence()

        val analysis = (useCase(date, date, PersonTarget.Self) as Result.Success).data

        assertEquals(5f, analysis.timeline.single().pollenMeasurements[PollenIndicator.GRASS])
        assertEquals(
            setOf(date),
            analysis.pollenComparisons.single { it.indicator == PollenIndicator.GRASS }
                .evidence.nonMedicationStats.exposedDates
        )
    }

    @Test
    fun `dominant pollen excludes forecast invalid and zero measurements`() = runTest {
        val date = "2026-06-01"
        coEvery { pollenRepository.getPollenData(any(), any()) } returns listOf(
            PollenMeasurement(measured = date, value = "999", station = 1, indicator = PollenIndicator.GRASS.id, isForecast = true),
            PollenMeasurement(measured = date, value = "invalid", station = 1, indicator = PollenIndicator.ALDER.id),
            PollenMeasurement(measured = date, value = "0", station = 1, indicator = PollenIndicator.HAZEL.id),
            PollenMeasurement(measured = date, value = "12", station = 1, indicator = PollenIndicator.BIRCH.id)
        )
        mockEvidence()

        val analysis = (useCase(date, date, PersonTarget.Self) as Result.Success).data

        assertEquals(PollenIndicator.BIRCH, analysis.timeline.single().dominantPollen)
        assertEquals(mapOf(PollenIndicator.BIRCH to 12f), analysis.timeline.single().pollenMeasurements)
    }

    @Test
    fun `incomplete evidence is analysed and marked as this device's records only`() = runTest {
        coEvery { pollenRepository.getPollenData(any(), any()) } returns emptyList()
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns Result.Success(
            EffectivenessEvidence(
                diaryEntries = emptyList(),
                symptomMarks = emptyList(),
                diarySymptoms = emptyList(),
                medicationEntries = emptyList(),
                symptomRecords = emptyList(),
                medicationRecords = emptyList(),
                isComplete = false
            )
        )

        val result = useCase("2026-06-01", "2026-06-10", PersonTarget.Self)

        val analysis = (result as Result.Success).data
        assertEquals(10, analysis.timeline.size)
        assertEquals(true, analysis.deviceRecordsOnly)
    }

    @Test
    fun `invalid reversed range is rejected before repositories are queried`() = runTest {
        val result = useCase("2026-06-10", "2026-06-01", PersonTarget.Self)

        assertTrue(result is Result.Error)
        coVerify(exactly = 0) { pollenRepository.getPollenData(any(), any()) }
        coVerify(exactly = 0) { evidenceRepository.getEvidenceInRange(any(), any(), any()) }
    }

    @Test
    fun `use case preserves cancellation`() = runTest {
        coEvery { pollenRepository.getPollenData(any(), any()) } throws CancellationException("context changed")
        mockEvidence()

        try {
            useCase("2026-06-01", "2026-06-10", PersonTarget.Self)
            fail("Expected cancellation to propagate")
        } catch (_: CancellationException) {
        }
    }

    @Test
    fun `a species with no exposure has no exposure to compare`() = runTest {
        val date = "2026-06-01"
        coEvery { pollenRepository.getPollenData(any(), any()) } returns emptyList()
        mockEvidence()

        val result = useCase(date, date, PersonTarget.Self)
        val analysis = (result as Result.Success).data
        
        val birchComparison = analysis.pollenComparisons.find { it.indicator == PollenIndicator.BIRCH }
        assertFalse(birchComparison!!.evidence.hasExposure)
    }

    @Test
    fun `sorts comparisons by exposure first then by marked and symptom days then by indicator order`() = runTest {
        val start = "2026-06-01"
        val end = "2026-06-10"

        val measurements = mutableListOf<PollenMeasurement>()
        (1..10).forEach { i ->
            val date = "2026-06-%02d".format(i)
            measurements.add(PollenMeasurement(measured = date, value = "10.0", station = 1, indicator = PollenIndicator.BIRCH.id))
            measurements.add(PollenMeasurement(measured = date, value = "10.0", station = 1, indicator = PollenIndicator.GRASS.id))
        }
        measurements.add(PollenMeasurement(measured = "2026-06-01", value = "10.0", station = 1, indicator = PollenIndicator.ALDER.id))
        
        coEvery { pollenRepository.getPollenData(any(), any()) } returns measurements
        
        val marks = listOf(1, 2, 3, 6, 7, 8).map { SymptomMark(date = "2026-06-%02d".format(it)) }
        
        mockEvidence(marks = marks, courses = listOf(zyrtec("2026-06-01", "2026-06-05")))

        val result = (useCase(start, end, PersonTarget.Self) as Result.Success).data
        val sorted = result.pollenComparisons
        
        assertEquals(PollenIndicator.BIRCH, sorted[0].indicator)
        assertTrue(sorted[0].evidence.hasExposure)
        
        assertEquals(PollenIndicator.GRASS, sorted[1].indicator)
        assertTrue(sorted[1].evidence.hasExposure)
        
        assertEquals(PollenIndicator.ALDER, sorted[2].indicator)
        assertTrue(sorted[2].evidence.hasExposure)
        val alderExposed = sorted[2].evidence.medicationStats.denominator + sorted[2].evidence.nonMedicationStats.denominator
        assertTrue(alderExposed > 0)
        
        val last = sorted.last()
        assertFalse(last.evidence.hasExposure)
        val lastExposed = last.evidence.medicationStats.denominator + last.evidence.nonMedicationStats.denominator
        assertEquals(0, lastExposed)
    }

    @Test
    fun `sorts comparisons by sum of marked day and symptom counts over rate`() = runTest {
        val start = "2026-06-01"
        val end = "2026-06-20"

        val measurements = mutableListOf<PollenMeasurement>()
        (11..20).forEach { i ->
            measurements.add(PollenMeasurement(measured = "2026-06-%02d".format(i), value = "10.0", station = 1, indicator = PollenIndicator.BIRCH.id))
        }
        (11..13).forEach { i ->
            measurements.add(PollenMeasurement(measured = "2026-06-%02d".format(i), value = "10.0", station = 1, indicator = PollenIndicator.GRASS.id))
        }

        coEvery { pollenRepository.getPollenData(any(), any()) } returns measurements
        
        val marks = (11..15).map { SymptomMark(date = "2026-06-%02d".format(it)) }
        val entries = (11..15).map { DiaryEntry(id = it.toLong(), date = "2026-06-%02d".format(it), overallSeverity = 3) }
        val diarySymptoms = (11..15).map { DiarySymptom(diaryEntryId = it.toLong(), symptomId = 1, severity = 3) }
        
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns Result.Success(
            EffectivenessEvidence(
                diaryEntries = entries,
                symptomMarks = marks,
                diarySymptoms = diarySymptoms,
                medicationEntries = emptyList(),
                symptomRecords = listOf(SymptomRecord(id = 1, nameEt = "Nohu", icon = "👃")),
                medicationRecords = emptyList()
            )
        )

        val result = (useCase(start, end, PersonTarget.Self) as Result.Success).data
        val sorted = result.pollenComparisons
        
        assertEquals(PollenIndicator.BIRCH, sorted[0].indicator)
        assertEquals(PollenIndicator.GRASS, sorted[1].indicator)
    }

    @Test
    fun `range validation accepts up to 1 year and rejects longer`() = runTest {
        coEvery { pollenRepository.getPollenData(any(), any()) } returns emptyList()
        mockEvidence()

        val result120 = useCase("2026-01-01", "2026-05-01", PersonTarget.Self)
        assertTrue(result120 is Result.Success, "Should accept 120 days")

        val result366 = useCase("2024-01-01", "2025-01-01", PersonTarget.Self)
        assertTrue(result366 is Result.Success, "Should accept 366 days (leap year)")

        val result367 = useCase("2024-01-01", "2025-01-02", PersonTarget.Self)
        assertTrue(result367 is Result.Error)
        assertEquals("Date range too large (max 1 year)", result367.message)
    }

    @Test
    fun `enesetunne quick mark alone does not qualify as recorded symptom day for numerator`() = runTest {
        val date = "2026-06-01"
        coEvery { pollenRepository.getPollenData(any(), any()) } returns listOf(
            PollenMeasurement(measured = date, value = "10.0", station = 1, indicator = PollenIndicator.BIRCH.id)
        )
        mockEvidence(marks = listOf(SymptomMark(date = date)))

        val result = useCase(date, date, PersonTarget.Self)
        assertTrue(result is Result.Success)
        val analysis = result.data
        val birch = analysis.pollenComparisons.single { it.indicator == PollenIndicator.BIRCH }
        val stats = birch.evidence.nonMedicationStats

        assertEquals(true, analysis.timeline.single().hasMarkedDay, "Should show marked day on timeline")
        assertEquals(false, analysis.timeline.single().hasSymptoms, "Marked day alone should NOT make hasSymptoms true")
        assertEquals(0, stats.numerator, "Enesetunne alone should NOT increment numerator")
    }

    @Test
    fun `a timestamped record date keeps its city, symptoms, mark and course`() = runTest {
        stubCity(PollenStation.TALLINN, birch("2026-05-10", "300", PollenStation.TALLINN))
        stubCity(PollenStation.TARTU, birch("2026-05-10", "5", PollenStation.TARTU))
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns Result.Success(
            EffectivenessEvidence(
                diaryEntries = listOf(DiaryEntry(id = 1, date = "2026-05-10T08:30:00Z", overallSeverity = 3, stationId = PollenStation.TALLINN.id)),
                symptomMarks = listOf(SymptomMark(date = "2026-05-10T08:30:00Z", stationId = PollenStation.TALLINN.id)),
                diarySymptoms = listOf(DiarySymptom(diaryEntryId = 1, symptomId = 1, severity = 3)),
                medicationEntries = listOf(MedicationEntry(id = 1, medicationId = 1, startDate = "2026-05-10T07:00:00Z", endDate = "2026-05-10T23:00:00Z")),
                symptomRecords = listOf(SymptomRecord(id = 1, nameEt = "Nohu", icon = "👃")),
                medicationRecords = listOf(MedicationRecord(id = 1, name = "Zyrtec"))
            )
        )

        val day = (useCase("2026-05-10", "2026-05-10", PersonTarget.Self, PollenStation.TARTU) as Result.Success).data.timeline.single()

        assertEquals(300f, day.pollenMeasurements[PollenIndicator.BIRCH], "the day follows the record's city")
        assertTrue(day.hasSymptoms)
        assertEquals(listOf(1L), day.symptoms.map { it.id })
        assertTrue(day.hasMarkedDay)
        assertTrue(day.isMedicationDay)
        assertTrue(day.isMedicationCourseActive)
        assertEquals(listOf(1L), day.medications.map { it.id })
    }

    @Test
    fun `a record at 00_30 Tallinn time (21_30Z the day before) lands on the Tallinn day`() = runTest {
        stubCity(PollenStation.TALLINN, birch("2026-05-09", "5", PollenStation.TALLINN), birch("2026-05-10", "300", PollenStation.TALLINN))
        stubCity(PollenStation.TARTU, birch("2026-05-09", "5", PollenStation.TARTU), birch("2026-05-10", "5", PollenStation.TARTU))
        mockEvidence(
            entries = listOf(DiaryEntry(id = 1, date = "2026-05-09T21:30:00Z", overallSeverity = 3, stationId = PollenStation.TALLINN.id)),
            marks = listOf(SymptomMark(date = "2026-05-09T21:30:00Z", stationId = PollenStation.TALLINN.id)),
            courses = listOf(zyrtec("2026-05-09T21:30:00Z", "2026-05-09T21:30:00Z"))
        )

        val (may9, may10) = (useCase("2026-05-09", "2026-05-10", PersonTarget.Self, PollenStation.TARTU) as Result.Success).data.timeline

        assertFalse(may9.hasSymptoms || may9.hasMarkedDay || may9.isMedicationDay)
        assertEquals(5f, may9.pollenMeasurements[PollenIndicator.BIRCH], "the day before follows the selected city")
        assertTrue(may10.hasSymptoms && may10.hasMarkedDay && may10.isMedicationDay)
        assertEquals(300f, may10.pollenMeasurements[PollenIndicator.BIRCH], "the Tallinn day follows the record's city")
    }

    @Test
    fun `a course end is compared by day, not by raw text`() = runTest {
        coEvery { pollenRepository.getPollenData(any(), any()) } returns emptyList()
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns Result.Success(
            EffectivenessEvidence(
                diaryEntries = emptyList(),
                symptomMarks = emptyList(),
                diarySymptoms = emptyList(),
                medicationEntries = listOf(MedicationEntry(id = 1, medicationId = 1, startDate = "2026-05-09", endDate = "2026-05-09T22:30:00Z")),
                symptomRecords = emptyList(),
                medicationRecords = listOf(MedicationRecord(id = 1, name = "Zyrtec"))
            )
        )

        val timeline = (useCase("2026-05-09", "2026-05-11", PersonTarget.Self) as Result.Success).data.timeline

        assertEquals(listOf(true, true, false), timeline.map { it.isMedicationCourseActive })
    }

    private fun birch(date: String, value: String, station: PollenStation) =
        PollenMeasurement(measured = "$date 00:00:00", value = value, station = station.id, indicator = PollenIndicator.BIRCH.id)

    private fun stubCity(station: PollenStation, vararg rows: PollenMeasurement) {
        coEvery { pollenRepository.getPollenData(any(), station) } returns rows.toList()
    }

    @Test
    fun `a record made in another city is scored against that city, days without records use the selected one`() = runTest {
        stubCity(PollenStation.TALLINN, birch("2026-05-10", "300", PollenStation.TALLINN), birch("2026-05-11", "300", PollenStation.TALLINN))
        stubCity(PollenStation.TARTU, birch("2026-05-10", "5", PollenStation.TARTU), birch("2026-05-11", "5", PollenStation.TARTU))
        mockEvidence(marks = listOf(SymptomMark(date = "2026-05-10", stationId = PollenStation.TALLINN.id)))

        val analysis = (useCase("2026-05-10", "2026-05-11", PersonTarget.Self, PollenStation.TARTU) as Result.Success).data

        assertEquals(300f, analysis.timeline[0].pollenMeasurements[PollenIndicator.BIRCH])
        assertEquals(PollenSeverity.HIGH, analysis.timeline[0].pollenSeverity)
        assertEquals(5f, analysis.timeline[1].pollenMeasurements[PollenIndicator.BIRCH], "a day without records follows the selected city")
        assertTrue(analysis.unavailableStations.isEmpty())
    }

    @Test
    fun `records from two cities on one day take the higher value per species`() = runTest {
        stubCity(PollenStation.TALLINN, birch("2026-05-10", "40", PollenStation.TALLINN))
        stubCity(PollenStation.TARTU, birch("2026-05-10", "90", PollenStation.TARTU))
        mockEvidence(
            entries = listOf(DiaryEntry(date = "2026-05-10", stationId = PollenStation.TALLINN.id)),
            marks = listOf(SymptomMark(date = "2026-05-10", stationId = PollenStation.TARTU.id))
        )

        val analysis = (useCase("2026-05-10", "2026-05-10", PersonTarget.Self, PollenStation.TALLINN) as Result.Success).data

        assertEquals(90f, analysis.timeline.single().pollenMeasurements[PollenIndicator.BIRCH])
    }

    @Test
    fun `a city that fails is reported and never replaced by another city`() = runTest {
        coEvery { pollenRepository.getPollenData(any(), PollenStation.TALLINN) } throws RuntimeException("offline")
        stubCity(PollenStation.TARTU, birch("2026-05-10", "90", PollenStation.TARTU), birch("2026-05-11", "90", PollenStation.TARTU))
        mockEvidence(marks = listOf(SymptomMark(date = "2026-05-10", stationId = PollenStation.TALLINN.id)))

        val result = useCase("2026-05-10", "2026-05-11", PersonTarget.Self, PollenStation.TARTU)

        val analysis = (result as Result.Success).data
        assertEquals(setOf(PollenStation.TALLINN), analysis.unavailableStations)
        assertTrue(analysis.timeline[0].pollenMeasurements.isEmpty(), "the Tallinn record day has no pollen")
        assertEquals(90f, analysis.timeline[1].pollenMeasurements[PollenIndicator.BIRCH])
    }

    @Test
    fun `a failed selected city makes days without records unknown and is reported`() = runTest {
        coEvery { pollenRepository.getPollenData(any(), PollenStation.TARTU) } throws RuntimeException("offline")
        stubCity(PollenStation.TALLINN, birch("2026-05-10", "90", PollenStation.TALLINN))
        mockEvidence(marks = listOf(SymptomMark(date = "2026-05-10", stationId = PollenStation.TALLINN.id)))

        val analysis = (useCase("2026-05-10", "2026-05-11", PersonTarget.Self, PollenStation.TARTU) as Result.Success).data

        assertFalse(analysis.timeline[0].isPollenUnknown, "the Tallinn record day loaded")
        assertTrue(analysis.timeline[1].isPollenUnknown, "a day without records follows the failed selected city")
        assertEquals(PollenSeverity.NONE, analysis.timeline[1].pollenSeverity)
        assertEquals(PollenStation.TARTU, analysis.selectedStation)
        assertEquals(PollenStation.TARTU, analysis.failedSelectedStation)
    }

    @Test
    fun `a failed selected city that no day follows is not reported as the selected city`() = runTest {
        coEvery { pollenRepository.getPollenData(any(), PollenStation.TARTU) } throws RuntimeException("offline")
        stubCity(PollenStation.TALLINN, birch("2026-05-10", "90", PollenStation.TALLINN))
        mockEvidence(marks = listOf(SymptomMark(date = "2026-05-10", stationId = PollenStation.TALLINN.id)))

        val analysis = (useCase("2026-05-10", "2026-05-10", PersonTarget.Self, PollenStation.TARTU) as Result.Success).data

        assertEquals(setOf(PollenStation.TARTU), analysis.unavailableStations)
        assertNull(analysis.selectedStation)
        assertNull(analysis.failedSelectedStation)
        assertFalse(analysis.timeline.single().isPollenUnknown)
    }

    @Test
    fun `a reading below the overlap threshold is not an exposure day`() = runTest {
        val date = "2026-06-01"
        coEvery { pollenRepository.getPollenData(any(), any()) } returns listOf(
            PollenMeasurement(measured = date, value = "0.4", station = 1, indicator = PollenIndicator.BIRCH.id),
            PollenMeasurement(measured = date, value = "1.0", station = 1, indicator = PollenIndicator.GRASS.id)
        )
        mockEvidence(entries = listOf(DiaryEntry(date = date, overallSeverity = 3)))

        val analysis = (useCase(date, date, PersonTarget.Self) as Result.Success).data

        assertEquals(0.4f, analysis.timeline.single().pollenMeasurements[PollenIndicator.BIRCH], "the timeline still shows the reading")
        val birchStats = analysis.pollenComparisons.firstOrNull { it.indicator == PollenIndicator.BIRCH }?.evidence
        assertEquals(0, birchStats?.nonMedicationStats?.denominator ?: 0)
        val grassStats = analysis.pollenComparisons.single { it.indicator == PollenIndicator.GRASS }
            .evidence.nonMedicationStats
        assertEquals(setOf(date), grassStats.exposedDates)
        assertEquals(setOf(date), grassStats.overlapDates)
    }

    @Test
    fun `an unknown day stays out of both cohorts`() = runTest {
        coEvery { pollenRepository.getPollenData(any(), PollenStation.TALLINN) } throws RuntimeException("offline")
        stubCity(PollenStation.TARTU, birch("2026-05-11", "90", PollenStation.TARTU))
        mockEvidence(
            marks = listOf(SymptomMark(date = "2026-05-10", stationId = PollenStation.TALLINN.id)),
            courses = listOf(zyrtec("2026-05-10", "2026-05-10"))
        )

        val analysis = (useCase("2026-05-10", "2026-05-11", PersonTarget.Self, PollenStation.TARTU) as Result.Success).data

        assertTrue(analysis.timeline[0].isPollenUnknown, "the failed record city's day is unknown")
        assertFalse(analysis.timeline[1].isPollenUnknown)
        assertNull(analysis.failedSelectedStation, "the selected city loaded")
        assertTrue(analysis.pollenComparisons.isNotEmpty())
        analysis.pollenComparisons.forEach { comparison ->
            listOf(comparison.evidence.medicationStats, comparison.evidence.nonMedicationStats).forEach { stats ->
                assertFalse("2026-05-10" in stats.exposedDates)
                assertFalse("2026-05-10" in stats.overlapDates)
            }
        }
        val birch = analysis.pollenComparisons.single { it.indicator == PollenIndicator.BIRCH }.evidence
        assertEquals(0, birch.medicationStats.denominator, "the medicated unknown day is not a medication day")
        assertEquals(1, birch.nonMedicationStats.denominator)
    }

    @Test
    fun `a day with one loaded city of two is not unknown`() = runTest {
        stubCity(PollenStation.TALLINN, birch("2026-05-10", "40", PollenStation.TALLINN))
        coEvery { pollenRepository.getPollenData(any(), PollenStation.TARTU) } throws RuntimeException("offline")
        mockEvidence(
            entries = listOf(DiaryEntry(date = "2026-05-10", stationId = PollenStation.TALLINN.id)),
            marks = listOf(SymptomMark(date = "2026-05-10", stationId = PollenStation.TARTU.id))
        )

        val analysis = (useCase("2026-05-10", "2026-05-10", PersonTarget.Self, PollenStation.TALLINN) as Result.Success).data

        assertFalse(analysis.timeline.single().isPollenUnknown)
        assertEquals(40f, analysis.timeline.single().pollenMeasurements[PollenIndicator.BIRCH])
    }

    @Test
    fun `a city that loads with zero rows stays loaded, not unknown`() = runTest {
        coEvery { pollenRepository.getPollenData(any(), any()) } returns emptyList()
        mockEvidence()

        val analysis = (useCase("2026-05-10", "2026-05-11", PersonTarget.Self, PollenStation.PARNU) as Result.Success).data

        assertTrue(analysis.timeline.none { it.isPollenUnknown })
        assertTrue(analysis.timeline.all { it.pollenSeverity == PollenSeverity.NONE })
        assertNull(analysis.failedSelectedStation)
    }

    @Test
    fun `every city failing is an error`() = runTest {
        coEvery { pollenRepository.getPollenData(any(), any()) } throws RuntimeException("offline")
        mockEvidence(marks = listOf(SymptomMark(date = "2026-05-10", stationId = PollenStation.TALLINN.id)))

        val result = useCase("2026-05-10", "2026-05-11", PersonTarget.Self, PollenStation.TARTU)

        assertTrue(result is Result.Error)
        assertEquals("offline", result.cause?.message)
    }

    @Test
    fun `without records only the selected city is fetched`() = runTest {
        coEvery { pollenRepository.getPollenData(any(), any()) } returns emptyList()
        mockEvidence()

        useCase("2026-05-10", "2026-05-11", PersonTarget.Self, PollenStation.PARNU)

        coVerify(exactly = 1) { pollenRepository.getPollenData(any(), PollenStation.PARNU) }
        coVerify(exactly = 1) { pollenRepository.getPollenData(any(), any()) }
    }

    private companion object {
        val ZYRTEC = MedicationRecord(id = 1, name = "Zyrtec", createdAt = 0)
    }
}
