package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.*
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IOieRepository
import io.mockk.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class GetEffectivenessTimelineUseCaseTest {

    private val oieRepository = mockk<IOieRepository>()
    private val evidenceRepository = mockk<IEffectivenessEvidenceRepository>()
    
    private lateinit var useCase: GetEffectivenessTimelineUseCase

    @Before
    fun setup() {
        useCase = GetEffectivenessTimelineUseCase(oieRepository, evidenceRepository)
    }

    private fun mockEvidence(
        entries: List<DiaryEntry> = emptyList(),
        marks: List<SymptomMark> = emptyList(),
        logs: List<MedicationTakenLog> = emptyList()
    ) {
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns Result.Success(
            EffectivenessEvidence(
                diaryEntries = entries,
                symptomMarks = marks,
                medicationLogs = logs,
                diarySymptoms = emptyList(),
                medicationEntries = emptyList(),
                symptomRecords = emptyList(),
                medicationRecords = emptyList()
            )
        )
    }

    @Test
    fun `returns aggregated data for each day in range`() = runBlocking {
        val start = "2026-06-01"
        val end = "2026-06-03"
        
        coEvery { oieRepository.getOieData(any(), any()) } returns listOf(
            OieMeasurement(measured = "2026-06-01 10:00:00", value = "105.0", station = 1, indicator = OieIndicator.BIRCH.id)
        )
        mockEvidence(
            marks = listOf(SymptomMark(date = "2026-06-02")),
            logs = listOf(MedicationTakenLog(medicationEntryId = 1, date = "2026-06-03"))
        )

        val result = useCase(start, end, PersonTarget.Self)

        assertTrue(result is Result.Success)
        val analysis = (result as Result.Success).data
        val data = analysis.timeline
        assertEquals(3, data.size)
        
        assertEquals("2026-06-01", data[0].date)
        assertEquals(OieIndicator.BIRCH, data[0].dominantOie)
        assertEquals(OieSeverity.HIGH, data[0].oieSeverity)
        
        assertEquals("2026-06-02", data[1].date)
        assertTrue(data[1].hasMarkedDay)
        assertFalse("Marked day alone is no longer a Recorded Symptom Day", data[1].hasSymptoms)
        
        assertEquals("2026-06-03", data[2].date)
        assertTrue(data[2].takenMedication)
    }

    @Test
    fun `tie-breaks multiple pollens with Tree over Grass`() = runBlocking {
        val date = "2026-06-01"
        
        coEvery { oieRepository.getOieData(any(), any()) } returns listOf(
            OieMeasurement(measured = "$date 10:00:00", value = "10.0", station = 1, indicator = OieIndicator.GRASS.id),
            OieMeasurement(measured = "$date 10:00:00", value = "10.0", station = 1, indicator = OieIndicator.BIRCH.id)
        )
        mockEvidence()

        val result = useCase(date, date, PersonTarget.Self)
        
        val analysis = (result as Result.Success).data
        val data = analysis.timeline[0]
        assertEquals(OieIndicator.BIRCH, data.dominantOie)
    }

    @Test
    fun `preserves date continuity for empty days`() = runBlocking {
        val start = "2026-06-01"
        val end = "2026-06-05"
        
        coEvery { oieRepository.getOieData(any(), any()) } returns emptyList()
        mockEvidence()

        val result = useCase(start, end, PersonTarget.Self)
        
        val analysis = (result as Result.Success).data
        val data = analysis.timeline
        assertEquals(5, data.size)
        data.forEach { day ->
            assertEquals(OieSeverity.NONE, day.oieSeverity)
            assertEquals(false, day.hasSymptoms)
            assertEquals(false, day.takenMedication)
        }
    }

    @Test
    fun `aggregates cohort evidence with the one-day exposure threshold`() = runBlocking {
        val start = "2026-06-01"
        val end = "2026-06-10"
        
        val measurements = (1..10).map { i ->
            OieMeasurement(
                measured = "2026-06-%02d".format(i),
                value = "10.0",
                station = 1,
                indicator = OieIndicator.BIRCH.id
            )
        }
        
        val medicationLogs = (1..4).map { i -> MedicationTakenLog(medicationEntryId = 1, date = "2026-06-%02d".format(i)) }
        val entries = (1..2).map { i -> DiaryEntry(id = i.toLong(), date = "2026-06-%02d".format(i), overallSeverity = 3) }
        
        val nonMedEntries = (5..7).map { i -> DiaryEntry(id = i.toLong(), date = "2026-06-%02d".format(i), overallSeverity = 3) }
        
        coEvery { oieRepository.getOieData(any(), any()) } returns measurements
        mockEvidence(entries = (entries + nonMedEntries), logs = medicationLogs)

        val result = useCase(start, end, PersonTarget.Self)
        assertTrue(result is Result.Success)
        val analysis = (result as Result.Success).data
        
        val birchComparison = analysis.oieComparisons.find { it.indicator == OieIndicator.BIRCH }
        assertNotNull(birchComparison)
        
        val evidence = birchComparison!!.evidence
        assertTrue(evidence is ComparisonEvidence.Comparable)
        val comparable = evidence as ComparisonEvidence.Comparable
        
        assertEquals(2, comparable.medicationStats.numerator)
        assertEquals(4, comparable.medicationStats.denominator)
        assertEquals(0.5f, comparable.medicationStats.rate, 0.001f)
        assertEquals(setOf("2026-06-01", "2026-06-02", "2026-06-03", "2026-06-04"), comparable.medicationStats.exposedDates)
        assertEquals(setOf("2026-06-01", "2026-06-02"), comparable.medicationStats.overlapDates)
        
        assertEquals(3, comparable.nonMedicationStats.numerator)
        assertEquals(6, comparable.nonMedicationStats.denominator)
        assertEquals(0.5f, comparable.nonMedicationStats.rate, 0.001f)
        assertEquals((5..10).map { "2026-06-%02d".format(it) }.toSet(), comparable.nonMedicationStats.exposedDates)
        assertEquals((5..7).map { "2026-06-%02d".format(it) }.toSet(), comparable.nonMedicationStats.overlapDates)
    }

    @Test
    fun `calculates marked day and symptom counts separately`() = runBlocking {
        val start = "2026-06-01"
        val end = "2026-06-05"
        
        coEvery { oieRepository.getOieData(any(), any()) } returns listOf(
            OieMeasurement(measured = "2026-06-01", value = "10.0", station = 1, indicator = OieIndicator.BIRCH.id),
            OieMeasurement(measured = "2026-06-02", value = "10.0", station = 1, indicator = OieIndicator.BIRCH.id),
            OieMeasurement(measured = "2026-06-03", value = "10.0", station = 1, indicator = OieIndicator.BIRCH.id)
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
                medicationLogs = emptyList(),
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
        val birch = analysis.oieComparisons.first { it.indicator == OieIndicator.BIRCH }.evidence.nonMedicationStats
        
        assertEquals(3, birch.numerator)
        assertEquals(2, birch.markedDayCount)
        assertEquals(2, birch.symptomCount)
        assertEquals(10f, birch.oieAvg, 0.001f)
    }

    @Test
    fun `preserves non-dominant pollen as exposure and supporting comparison date`() = runBlocking {
        val date = "2026-06-01"
        coEvery { oieRepository.getOieData(any(), any()) } returns listOf(
            OieMeasurement(measured = date, value = "20.0", station = 1, indicator = OieIndicator.BIRCH.id),
            OieMeasurement(measured = date, value = "5.0", station = 1, indicator = OieIndicator.GRASS.id)
        )
        mockEvidence(entries = listOf(DiaryEntry(date = date, overallSeverity = 3)))

        val analysis = (useCase(date, date, PersonTarget.Self) as Result.Success).data

        assertEquals(OieIndicator.BIRCH, analysis.timeline.single().dominantOie)
        assertEquals(
            mapOf(OieIndicator.BIRCH to 20f, OieIndicator.GRASS to 5f),
            analysis.timeline.single().oieMeasurements
        )
        val grassStats = analysis.oieComparisons.single { it.indicator == OieIndicator.GRASS }
            .evidence.nonMedicationStats
        assertEquals(setOf(date), grassStats.exposedDates)
        assertEquals(setOf(date), grassStats.overlapDates)
    }

    @Test
    fun `uses positive finite duplicate measurement regardless of source order`() = runBlocking {
        val date = "2026-06-01"
        coEvery { oieRepository.getOieData(any(), any()) } returns listOf(
            OieMeasurement(measured = date, value = "0", station = 1, indicator = OieIndicator.GRASS.id),
            OieMeasurement(measured = date, value = "invalid", station = 1, indicator = OieIndicator.GRASS.id),
            OieMeasurement(measured = date, value = "5.0", station = 1, indicator = OieIndicator.GRASS.id),
            OieMeasurement(measured = date, value = "Infinity", station = 1, indicator = OieIndicator.GRASS.id)
        )
        mockEvidence()

        val analysis = (useCase(date, date, PersonTarget.Self) as Result.Success).data

        assertEquals(5f, analysis.timeline.single().oieMeasurements[OieIndicator.GRASS])
        assertEquals(
            setOf(date),
            analysis.oieComparisons.single { it.indicator == OieIndicator.GRASS }
                .evidence.nonMedicationStats.exposedDates
        )
    }

    @Test
    fun `dominant pollen excludes forecast invalid and zero measurements`() = runBlocking {
        val date = "2026-06-01"
        coEvery { oieRepository.getOieData(any(), any()) } returns listOf(
            OieMeasurement(measured = date, value = "999", station = 1, indicator = OieIndicator.GRASS.id, isForecast = true),
            OieMeasurement(measured = date, value = "invalid", station = 1, indicator = OieIndicator.ALDER.id),
            OieMeasurement(measured = date, value = "0", station = 1, indicator = OieIndicator.HAZEL.id),
            OieMeasurement(measured = date, value = "12", station = 1, indicator = OieIndicator.BIRCH.id)
        )
        mockEvidence()

        val analysis = (useCase(date, date, PersonTarget.Self) as Result.Success).data

        assertEquals(OieIndicator.BIRCH, analysis.timeline.single().dominantOie)
        assertEquals(mapOf(OieIndicator.BIRCH to 12f), analysis.timeline.single().oieMeasurements)
    }

    @Test
    fun `returns Loading when evidence is incomplete`() = runBlocking {
        coEvery { oieRepository.getOieData(any(), any()) } returns emptyList()
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns Result.Success(
            EffectivenessEvidence(
                diaryEntries = emptyList(),
                symptomMarks = emptyList(),
                medicationLogs = emptyList(),
                diarySymptoms = emptyList(),
                medicationEntries = emptyList(),
                symptomRecords = emptyList(),
                medicationRecords = emptyList(),
                isComplete = false
            )
        )

        val result = useCase("2026-06-01", "2026-06-10", PersonTarget.LinkedChild("child_1"))

        assertEquals(Result.Loading, result)
    }

    @Test
    fun `invalid reversed range is rejected before repositories are queried`() = runBlocking {
        val result = useCase("2026-06-10", "2026-06-01", PersonTarget.Self)

        assertTrue(result is Result.Error)
        coVerify(exactly = 0) { oieRepository.getOieData(any(), any()) }
        coVerify(exactly = 0) { evidenceRepository.getEvidenceInRange(any(), any(), any()) }
    }

    @Test
    fun `use case preserves cancellation`() = runBlocking {
        coEvery { oieRepository.getOieData(any(), any()) } throws CancellationException("context changed")
        mockEvidence()

        try {
            useCase("2026-06-01", "2026-06-10", PersonTarget.Self)
            fail("Expected cancellation to propagate")
        } catch (_: CancellationException) {
        }
    }

    @Test
    fun `marks insufficient data when no exposure`() = runBlocking {
        val date = "2026-06-01"
        coEvery { oieRepository.getOieData(any(), any()) } returns emptyList()
        mockEvidence()

        val result = useCase(date, date, PersonTarget.Self)
        val analysis = (result as Result.Success).data
        
        val birchComparison = analysis.oieComparisons.find { it.indicator == OieIndicator.BIRCH }
        assertTrue(birchComparison!!.evidence is ComparisonEvidence.Insufficient)
    }

    @Test
    fun `sorts comparisons by comparable first then by marked and symptom days then by indicator order`() = runBlocking {
        val start = "2026-06-01"
        val end = "2026-06-10"

        val measurements = mutableListOf<OieMeasurement>()
        (1..10).forEach { i ->
            val date = "2026-06-%02d".format(i)
            measurements.add(OieMeasurement(measured = date, value = "10.0", station = 1, indicator = OieIndicator.BIRCH.id))
            measurements.add(OieMeasurement(measured = date, value = "10.0", station = 1, indicator = OieIndicator.GRASS.id))
        }
        measurements.add(OieMeasurement(measured = "2026-06-01", value = "10.0", station = 1, indicator = OieIndicator.ALDER.id))
        
        coEvery { oieRepository.getOieData(any(), any()) } returns measurements
        
        val logs = (1..5).map { MedicationTakenLog(medicationEntryId = 1, date = "2026-06-%02d".format(it)) }
        
        val marks = listOf(1, 2, 3, 6, 7, 8).map { SymptomMark(date = "2026-06-%02d".format(it)) }
        
        mockEvidence(marks = marks, logs = logs)

        val result = (useCase(start, end, PersonTarget.Self) as Result.Success).data
        val sorted = result.oieComparisons
        
        assertEquals(OieIndicator.BIRCH, sorted[0].indicator)
        assertTrue(sorted[0].evidence is ComparisonEvidence.Comparable)
        
        assertEquals(OieIndicator.GRASS, sorted[1].indicator)
        assertTrue(sorted[1].evidence is ComparisonEvidence.Comparable)
        
        assertEquals(OieIndicator.ALDER, sorted[2].indicator)
        assertTrue(sorted[2].evidence is ComparisonEvidence.Comparable)
        val alderExposed = sorted[2].evidence.medicationStats.denominator + sorted[2].evidence.nonMedicationStats.denominator
        assertTrue(alderExposed > 0)
        
        val last = sorted.last()
        assertTrue(last.evidence is ComparisonEvidence.Insufficient)
        val lastExposed = last.evidence.medicationStats.denominator + last.evidence.nonMedicationStats.denominator
        assertEquals(0, lastExposed)
    }

    @Test
    fun `sorts comparisons by sum of marked day and symptom counts over rate`() = runBlocking {
        val start = "2026-06-01"
        val end = "2026-06-20"

        val measurements = mutableListOf<OieMeasurement>()
        (11..20).forEach { i ->
            measurements.add(OieMeasurement(measured = "2026-06-%02d".format(i), value = "10.0", station = 1, indicator = OieIndicator.BIRCH.id))
        }
        (11..13).forEach { i ->
            measurements.add(OieMeasurement(measured = "2026-06-%02d".format(i), value = "10.0", station = 1, indicator = OieIndicator.GRASS.id))
        }

        coEvery { oieRepository.getOieData(any(), any()) } returns measurements
        
        val marks = (11..15).map { SymptomMark(date = "2026-06-%02d".format(it)) }
        val entries = (11..15).map { DiaryEntry(id = it.toLong(), date = "2026-06-%02d".format(it), overallSeverity = 3) }
        val diarySymptoms = (11..15).map { DiarySymptom(diaryEntryId = it.toLong(), symptomId = 1, severity = 3) }
        
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns Result.Success(
            EffectivenessEvidence(
                diaryEntries = entries,
                symptomMarks = marks,
                medicationLogs = emptyList(),
                diarySymptoms = diarySymptoms,
                medicationEntries = emptyList(),
                symptomRecords = listOf(SymptomRecord(id = 1, nameEt = "Nohu", icon = "👃")),
                medicationRecords = emptyList()
            )
        )

        val result = (useCase(start, end, PersonTarget.Self) as Result.Success).data
        val sorted = result.oieComparisons
        
        assertEquals(OieIndicator.BIRCH, sorted[0].indicator)
        assertEquals(OieIndicator.GRASS, sorted[1].indicator)
    }

    @Test
    fun `range validation accepts up to 1 year and rejects longer`() = runBlocking {
        coEvery { oieRepository.getOieData(any(), any()) } returns emptyList()
        mockEvidence()

        val result120 = useCase("2026-01-01", "2026-05-01", PersonTarget.Self)
        assertTrue("Should accept 120 days", result120 is Result.Success)

        val result366 = useCase("2024-01-01", "2025-01-01", PersonTarget.Self)
        assertTrue("Should accept 366 days (leap year)", result366 is Result.Success)

        val result367 = useCase("2024-01-01", "2025-01-02", PersonTarget.Self)
        assertTrue(result367 is Result.Error)
        assertEquals("Date range too large (max 1 year)", (result367 as Result.Error).message)
    }

    @Test
    fun `enesetunne quick mark alone does not qualify as recorded symptom day for numerator`() = runBlocking {
        val date = "2026-06-01"
        coEvery { oieRepository.getOieData(any(), any()) } returns listOf(
            OieMeasurement(measured = date, value = "10.0", station = 1, indicator = OieIndicator.BIRCH.id)
        )
        mockEvidence(marks = listOf(SymptomMark(date = date)))

        val result = useCase(date, date, PersonTarget.Self)
        assertTrue(result is Result.Success)
        val analysis = (result as Result.Success).data
        val birch = analysis.oieComparisons.single { it.indicator == OieIndicator.BIRCH }
        val stats = birch.evidence.nonMedicationStats

        assertEquals("Should show marked day on timeline", true, analysis.timeline.single().hasMarkedDay)
        assertEquals("Marked day alone should NOT make hasSymptoms true", false, analysis.timeline.single().hasSymptoms)
        assertEquals("Enesetunne alone should NOT increment numerator", 0, stats.numerator)
    }

    @Test
    fun `a timestamped record date keeps its city, symptoms, mark, dose and course`() = runBlocking {
        stubCity(OieStation.TALLINN, birch("2026-05-10", "300", OieStation.TALLINN))
        stubCity(OieStation.TARTU, birch("2026-05-10", "5", OieStation.TARTU))
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns Result.Success(
            EffectivenessEvidence(
                diaryEntries = listOf(DiaryEntry(id = 1, date = "2026-05-10T08:30:00Z", overallSeverity = 3, stationId = OieStation.TALLINN.id)),
                symptomMarks = listOf(SymptomMark(date = "2026-05-10T08:30:00Z", stationId = OieStation.TALLINN.id)),
                medicationLogs = listOf(MedicationTakenLog(medicationEntryId = 1, date = "2026-05-10T09:00:00Z")),
                diarySymptoms = listOf(DiarySymptom(diaryEntryId = 1, symptomId = 1, severity = 3)),
                medicationEntries = listOf(MedicationEntry(id = 1, medicationId = 1, startDate = "2026-05-10T07:00:00Z", endDate = "2026-05-10T23:00:00Z")),
                symptomRecords = listOf(SymptomRecord(id = 1, nameEt = "Nohu", icon = "👃")),
                medicationRecords = listOf(MedicationRecord(id = 1, name = "Zyrtec"))
            )
        )

        val day = (useCase("2026-05-10", "2026-05-10", PersonTarget.Self, OieStation.TARTU) as Result.Success).data.timeline.single()

        assertEquals("the day follows the record's city", 300f, day.oieMeasurements[OieIndicator.BIRCH])
        assertTrue(day.hasSymptoms)
        assertEquals(listOf(1L), day.symptoms.map { it.id })
        assertTrue(day.hasMarkedDay)
        assertTrue(day.takenMedication)
        assertTrue(day.isMedicationCourseActive)
        assertEquals(listOf(1L), day.medications.map { it.id })
    }

    @Test
    fun `a record at 00_30 Tallinn time (21_30Z the day before) lands on the Tallinn day`() = runBlocking {
        stubCity(OieStation.TALLINN, birch("2026-05-09", "5", OieStation.TALLINN), birch("2026-05-10", "300", OieStation.TALLINN))
        stubCity(OieStation.TARTU, birch("2026-05-09", "5", OieStation.TARTU), birch("2026-05-10", "5", OieStation.TARTU))
        mockEvidence(
            entries = listOf(DiaryEntry(id = 1, date = "2026-05-09T21:30:00Z", overallSeverity = 3, stationId = OieStation.TALLINN.id)),
            marks = listOf(SymptomMark(date = "2026-05-09T21:30:00Z", stationId = OieStation.TALLINN.id)),
            logs = listOf(MedicationTakenLog(medicationEntryId = 1, date = "2026-05-09T21:30:00Z"))
        )

        val (may9, may10) = (useCase("2026-05-09", "2026-05-10", PersonTarget.Self, OieStation.TARTU) as Result.Success).data.timeline

        assertFalse(may9.hasSymptoms || may9.hasMarkedDay || may9.takenMedication)
        assertEquals("the day before follows the selected city", 5f, may9.oieMeasurements[OieIndicator.BIRCH])
        assertTrue(may10.hasSymptoms && may10.hasMarkedDay && may10.takenMedication)
        assertEquals("the Tallinn day follows the record's city", 300f, may10.oieMeasurements[OieIndicator.BIRCH])
    }

    @Test
    fun `a course end is compared by day, not by raw text`() = runBlocking {
        coEvery { oieRepository.getOieData(any(), any()) } returns emptyList()
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns Result.Success(
            EffectivenessEvidence(
                diaryEntries = emptyList(),
                symptomMarks = emptyList(),
                medicationLogs = emptyList(),
                diarySymptoms = emptyList(),
                medicationEntries = listOf(MedicationEntry(id = 1, medicationId = 1, startDate = "2026-05-09", endDate = "2026-05-09T22:30:00Z")),
                symptomRecords = emptyList(),
                medicationRecords = listOf(MedicationRecord(id = 1, name = "Zyrtec"))
            )
        )

        val timeline = (useCase("2026-05-09", "2026-05-11", PersonTarget.Self) as Result.Success).data.timeline

        assertEquals(listOf(true, true, false), timeline.map { it.isMedicationCourseActive })
    }

    private fun birch(date: String, value: String, station: OieStation) =
        OieMeasurement(measured = "$date 00:00:00", value = value, station = station.id, indicator = OieIndicator.BIRCH.id)

    private fun stubCity(station: OieStation, vararg rows: OieMeasurement) {
        coEvery { oieRepository.getOieData(any(), station) } returns rows.toList()
    }

    @Test
    fun `a record made in another city is scored against that city, days without records use the selected one`() = runBlocking {
        stubCity(OieStation.TALLINN, birch("2026-05-10", "300", OieStation.TALLINN), birch("2026-05-11", "300", OieStation.TALLINN))
        stubCity(OieStation.TARTU, birch("2026-05-10", "5", OieStation.TARTU), birch("2026-05-11", "5", OieStation.TARTU))
        mockEvidence(marks = listOf(SymptomMark(date = "2026-05-10", stationId = OieStation.TALLINN.id)))

        val analysis = (useCase("2026-05-10", "2026-05-11", PersonTarget.Self, OieStation.TARTU) as Result.Success).data

        assertEquals(300f, analysis.timeline[0].oieMeasurements[OieIndicator.BIRCH])
        assertEquals(OieSeverity.HIGH, analysis.timeline[0].oieSeverity)
        assertEquals("a day without records follows the selected city", 5f, analysis.timeline[1].oieMeasurements[OieIndicator.BIRCH])
        assertTrue(analysis.unavailableStations.isEmpty())
    }

    @Test
    fun `records from two cities on one day take the higher value per species`() = runBlocking {
        stubCity(OieStation.TALLINN, birch("2026-05-10", "40", OieStation.TALLINN))
        stubCity(OieStation.TARTU, birch("2026-05-10", "90", OieStation.TARTU))
        mockEvidence(
            entries = listOf(DiaryEntry(date = "2026-05-10", stationId = OieStation.TALLINN.id)),
            marks = listOf(SymptomMark(date = "2026-05-10", stationId = OieStation.TARTU.id))
        )

        val analysis = (useCase("2026-05-10", "2026-05-10", PersonTarget.Self, OieStation.TALLINN) as Result.Success).data

        assertEquals(90f, analysis.timeline.single().oieMeasurements[OieIndicator.BIRCH])
    }

    @Test
    fun `a city that fails is reported and never replaced by another city`() = runBlocking {
        coEvery { oieRepository.getOieData(any(), OieStation.TALLINN) } throws RuntimeException("offline")
        stubCity(OieStation.TARTU, birch("2026-05-10", "90", OieStation.TARTU), birch("2026-05-11", "90", OieStation.TARTU))
        mockEvidence(marks = listOf(SymptomMark(date = "2026-05-10", stationId = OieStation.TALLINN.id)))

        val result = useCase("2026-05-10", "2026-05-11", PersonTarget.Self, OieStation.TARTU)

        val analysis = (result as Result.Success).data
        assertEquals(setOf(OieStation.TALLINN), analysis.unavailableStations)
        assertTrue("the Tallinn record day has no pollen", analysis.timeline[0].oieMeasurements.isEmpty())
        assertEquals(90f, analysis.timeline[1].oieMeasurements[OieIndicator.BIRCH])
    }

    @Test
    fun `a failed selected city makes days without records unknown and is reported`() = runBlocking {
        coEvery { oieRepository.getOieData(any(), OieStation.TARTU) } throws RuntimeException("offline")
        stubCity(OieStation.TALLINN, birch("2026-05-10", "90", OieStation.TALLINN))
        mockEvidence(marks = listOf(SymptomMark(date = "2026-05-10", stationId = OieStation.TALLINN.id)))

        val analysis = (useCase("2026-05-10", "2026-05-11", PersonTarget.Self, OieStation.TARTU) as Result.Success).data

        assertFalse("the Tallinn record day loaded", analysis.timeline[0].isOieUnknown)
        assertTrue("a day without records follows the failed selected city", analysis.timeline[1].isOieUnknown)
        assertEquals(OieSeverity.NONE, analysis.timeline[1].oieSeverity)
        assertEquals(OieStation.TARTU, analysis.selectedStation)
        assertEquals(OieStation.TARTU, analysis.failedSelectedStation)
    }

    @Test
    fun `a failed selected city that no day follows is not reported as the selected city`() = runBlocking {
        coEvery { oieRepository.getOieData(any(), OieStation.TARTU) } throws RuntimeException("offline")
        stubCity(OieStation.TALLINN, birch("2026-05-10", "90", OieStation.TALLINN))
        mockEvidence(marks = listOf(SymptomMark(date = "2026-05-10", stationId = OieStation.TALLINN.id)))

        val analysis = (useCase("2026-05-10", "2026-05-10", PersonTarget.Self, OieStation.TARTU) as Result.Success).data

        assertEquals(setOf(OieStation.TARTU), analysis.unavailableStations)
        assertNull(analysis.selectedStation)
        assertNull(analysis.failedSelectedStation)
        assertFalse(analysis.timeline.single().isOieUnknown)
    }

    @Test
    fun `a reading below the overlap threshold is not an exposure day`() = runBlocking {
        val date = "2026-06-01"
        coEvery { oieRepository.getOieData(any(), any()) } returns listOf(
            OieMeasurement(measured = date, value = "0.4", station = 1, indicator = OieIndicator.BIRCH.id),
            OieMeasurement(measured = date, value = "1.0", station = 1, indicator = OieIndicator.GRASS.id)
        )
        mockEvidence(entries = listOf(DiaryEntry(date = date, overallSeverity = 3)))

        val analysis = (useCase(date, date, PersonTarget.Self) as Result.Success).data

        assertEquals("the timeline still shows the reading", 0.4f, analysis.timeline.single().oieMeasurements[OieIndicator.BIRCH])
        val birchStats = analysis.oieComparisons.firstOrNull { it.indicator == OieIndicator.BIRCH }?.evidence
        assertEquals(0, birchStats?.nonMedicationStats?.denominator ?: 0)
        val grassStats = analysis.oieComparisons.single { it.indicator == OieIndicator.GRASS }
            .evidence.nonMedicationStats
        assertEquals(setOf(date), grassStats.exposedDates)
        assertEquals(setOf(date), grassStats.overlapDates)
    }

    @Test
    fun `an unknown day stays out of both cohorts`() = runBlocking {
        coEvery { oieRepository.getOieData(any(), OieStation.TALLINN) } throws RuntimeException("offline")
        stubCity(OieStation.TARTU, birch("2026-05-11", "90", OieStation.TARTU))
        mockEvidence(
            marks = listOf(SymptomMark(date = "2026-05-10", stationId = OieStation.TALLINN.id)),
            logs = listOf(MedicationTakenLog(medicationEntryId = 1L, date = "2026-05-10"))
        )

        val analysis = (useCase("2026-05-10", "2026-05-11", PersonTarget.Self, OieStation.TARTU) as Result.Success).data

        assertTrue("the failed record city's day is unknown", analysis.timeline[0].isOieUnknown)
        assertFalse(analysis.timeline[1].isOieUnknown)
        assertNull("the selected city loaded", analysis.failedSelectedStation)
        assertTrue(analysis.oieComparisons.isNotEmpty())
        analysis.oieComparisons.forEach { comparison ->
            listOf(comparison.evidence.medicationStats, comparison.evidence.nonMedicationStats).forEach { stats ->
                assertFalse("2026-05-10" in stats.exposedDates)
                assertFalse("2026-05-10" in stats.overlapDates)
            }
        }
        val birch = analysis.oieComparisons.single { it.indicator == OieIndicator.BIRCH }.evidence
        assertEquals("the medicated unknown day is not a medication day", 0, birch.medicationStats.denominator)
        assertEquals(1, birch.nonMedicationStats.denominator)
    }

    @Test
    fun `a day with one loaded city of two is not unknown`() = runBlocking {
        stubCity(OieStation.TALLINN, birch("2026-05-10", "40", OieStation.TALLINN))
        coEvery { oieRepository.getOieData(any(), OieStation.TARTU) } throws RuntimeException("offline")
        mockEvidence(
            entries = listOf(DiaryEntry(date = "2026-05-10", stationId = OieStation.TALLINN.id)),
            marks = listOf(SymptomMark(date = "2026-05-10", stationId = OieStation.TARTU.id))
        )

        val analysis = (useCase("2026-05-10", "2026-05-10", PersonTarget.Self, OieStation.TALLINN) as Result.Success).data

        assertFalse(analysis.timeline.single().isOieUnknown)
        assertEquals(40f, analysis.timeline.single().oieMeasurements[OieIndicator.BIRCH])
    }

    @Test
    fun `a city that loads with zero rows stays loaded, not unknown`() = runBlocking {
        coEvery { oieRepository.getOieData(any(), any()) } returns emptyList()
        mockEvidence()

        val analysis = (useCase("2026-05-10", "2026-05-11", PersonTarget.Self, OieStation.PARNU) as Result.Success).data

        assertTrue(analysis.timeline.none { it.isOieUnknown })
        assertTrue(analysis.timeline.all { it.oieSeverity == OieSeverity.NONE })
        assertNull(analysis.failedSelectedStation)
    }

    @Test
    fun `every city failing is an error`() = runBlocking {
        coEvery { oieRepository.getOieData(any(), any()) } throws RuntimeException("offline")
        mockEvidence(marks = listOf(SymptomMark(date = "2026-05-10", stationId = OieStation.TALLINN.id)))

        val result = useCase("2026-05-10", "2026-05-11", PersonTarget.Self, OieStation.TARTU)

        assertTrue(result is Result.Error)
        assertEquals("offline", (result as Result.Error).cause?.message)
    }

    @Test
    fun `without records only the selected city is fetched`() = runBlocking {
        coEvery { oieRepository.getOieData(any(), any()) } returns emptyList()
        mockEvidence()

        useCase("2026-05-10", "2026-05-11", PersonTarget.Self, OieStation.PARNU)

        coVerify(exactly = 1) { oieRepository.getOieData(any(), OieStation.PARNU) }
        coVerify(exactly = 1) { oieRepository.getOieData(any(), any()) }
    }
}
