package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.*
import ee.nano.domain.repository.IDiaryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IOieRepository
import io.mockk.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class GetEffectivenessTimelineUseCaseTest {

    private val oieRepository = mockk<IOieRepository>()
    private val diaryRepository = mockk<IDiaryRepository>()
    private val medicationRepository = mockk<IMedicationRepository>()
    
    private lateinit var useCase: GetEffectivenessTimelineUseCase

    @Before
    fun setup() {
        useCase = GetEffectivenessTimelineUseCase(oieRepository, diaryRepository, medicationRepository)
        
        coEvery { diaryRepository.getAllSymptomsOnce() } returns emptyList()
        coEvery { diaryRepository.getDiarySymptomsInRange(any(), any(), any()) } returns emptyList()
        coEvery { medicationRepository.getAllMedicationsUnfilteredOnce() } returns emptyList()
        coEvery { medicationRepository.getMedicationEntriesInRange(any(), any(), any()) } returns emptyList()
    }

    @Test
    fun `returns aggregated data for each day in range`() = runBlocking {
        val start = "2026-06-01"
        val end = "2026-06-03"
        
        coEvery { oieRepository.getOieData(any(), any()) } returns listOf(
            OieMeasurement(measured = "2026-06-01 10:00:00", value = "15.0", station = 1, indicator = OieIndicator.BIRCH.id)
        )
        coEvery { diaryRepository.getEntriesInRange(any(), any(), any()) } returns emptyList()
        coEvery { diaryRepository.getSymptomMarksInRange(any(), any(), any()) } returns listOf(
            SymptomMark(date = "2026-06-02")
        )
        coEvery { medicationRepository.getMedicationTakenLogsInRange(any(), any(), any()) } returns listOf(
            MedicationTakenLog(medicationEntryId = 1, date = "2026-06-03")
        )

        val result = useCase(start, end)

        assertTrue(result is Result.Success)
        val analysis = (result as Result.Success).data
        val data = analysis.timeline
        assertEquals(3, data.size)
        
        assertEquals("2026-06-01", data[0].date)
        assertEquals(OieIndicator.BIRCH, data[0].dominantOie)
        assertEquals(OieSeverity.HIGH, data[0].oieSeverity)
        
        assertEquals("2026-06-02", data[1].date)
        assertTrue(data[1].hasSymptoms)
        
        assertEquals("2026-06-03", data[2].date)
        assertTrue(data[2].takenMedication)
    }

    @Test
    fun `tie-breaks multiple oies with Tree over Grass`() = runBlocking {
        val date = "2026-06-01"
        
        coEvery { oieRepository.getOieData(any(), any()) } returns listOf(
            OieMeasurement(measured = "$date 10:00:00", value = "10.0", station = 1, indicator = OieIndicator.GRASS.id),
            OieMeasurement(measured = "$date 10:00:00", value = "10.0", station = 1, indicator = OieIndicator.BIRCH.id)
        )
        coEvery { diaryRepository.getEntriesInRange(any(), any(), any()) } returns emptyList()
        coEvery { diaryRepository.getSymptomMarksInRange(any(), any(), any()) } returns emptyList()
        coEvery { medicationRepository.getMedicationTakenLogsInRange(any(), any(), any()) } returns emptyList()

        val result = useCase(date, date)
        
        val analysis = (result as Result.Success).data
        val data = analysis.timeline[0]
        assertEquals(OieIndicator.BIRCH, data.dominantOie)
    }

    @Test
    fun `preserves date continuity for empty days`() = runBlocking {
        val start = "2026-06-01"
        val end = "2026-06-05"
        
        coEvery { oieRepository.getOieData(any(), any()) } returns emptyList()
        coEvery { diaryRepository.getEntriesInRange(any(), any(), any()) } returns emptyList()
        coEvery { diaryRepository.getSymptomMarksInRange(any(), any(), any()) } returns emptyList()
        coEvery { medicationRepository.getMedicationTakenLogsInRange(any(), any(), any()) } returns emptyList()

        val result = useCase(start, end)
        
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
    fun `aggregates cohort evidence with three-day threshold`() = runBlocking {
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
        val marks = (1..2).map { i -> SymptomMark(date = "2026-06-%02d".format(i)) }
        
        val nonMedMarks = (5..7).map { i -> SymptomMark(date = "2026-06-%02d".format(i)) }
        
        coEvery { oieRepository.getOieData(any(), any()) } returns measurements
        coEvery { diaryRepository.getEntriesInRange(any(), any(), any()) } returns emptyList()
        coEvery { diaryRepository.getSymptomMarksInRange(any(), any(), any()) } returns (marks + nonMedMarks)
        coEvery { medicationRepository.getMedicationTakenLogsInRange(any(), any(), any()) } returns medicationLogs

        val result = useCase(start, end)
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
        
        assertEquals(3, comparable.nonMedicationStats.numerator)
        assertEquals(6, comparable.nonMedicationStats.denominator)
        assertEquals(0.5f, comparable.nonMedicationStats.rate, 0.001f)
        
        assertEquals(0f, comparable.difference, 0.001f)
    }

    @Test
    fun `calculates precise unrounded difference`() = runBlocking {
        val start = "2026-06-01"
        val end = "2026-06-06"
        
        val measurements = (1..6).map { i ->
            OieMeasurement(
                measured = "2026-06-%02d".format(i),
                value = "10.0",
                station = 1,
                indicator = OieIndicator.BIRCH.id
            )
        }
        
        val medicationLogs = (1..3).map { i -> MedicationTakenLog(medicationEntryId = 1, date = "2026-06-%02d".format(i)) }
        val marks = listOf(SymptomMark(date = "2026-06-01"))
        
        val nonMedMarks = listOf(SymptomMark(date = "2026-06-04"), SymptomMark(date = "2026-06-05"))
        
        coEvery { oieRepository.getOieData(any(), any()) } returns measurements
        coEvery { diaryRepository.getEntriesInRange(any(), any(), any()) } returns emptyList()
        coEvery { diaryRepository.getSymptomMarksInRange(any(), any(), any()) } returns (marks + nonMedMarks)
        coEvery { medicationRepository.getMedicationTakenLogsInRange(any(), any(), any()) } returns medicationLogs

        val result = useCase(start, end)
        val analysis = (result as Result.Success).data
        val birchComparison = analysis.oieComparisons.find { it.indicator == OieIndicator.BIRCH }
        val comparable = birchComparison!!.evidence as ComparisonEvidence.Comparable
        
        assertEquals(-0.3333f, comparable.difference, 0.0001f)
    }

    @Test
    fun `marks insufficient data when below three-day threshold`() = runBlocking {
        val date = "2026-06-01"
        coEvery { oieRepository.getOieData(any(), any()) } returns listOf(
            OieMeasurement(measured = date, value = "10.0", station = 1, indicator = OieIndicator.BIRCH.id)
        )
        coEvery { diaryRepository.getEntriesInRange(any(), any(), any()) } returns emptyList()
        coEvery { diaryRepository.getSymptomMarksInRange(any(), any(), any()) } returns emptyList()
        coEvery { medicationRepository.getMedicationTakenLogsInRange(any(), any(), any()) } returns emptyList()

        val result = useCase(date, date)
        val analysis = (result as Result.Success).data
        
        val birchComparison = analysis.oieComparisons.find { it.indicator == OieIndicator.BIRCH }
        assertTrue(birchComparison!!.evidence is ComparisonEvidence.Insufficient)
    }
}
