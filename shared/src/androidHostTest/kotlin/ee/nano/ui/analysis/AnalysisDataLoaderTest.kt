package ee.nano.ui.analysis

import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.MeasuredPollenFailure
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.analysis.AnalysisOrchestrator
import ee.nano.util.DateUtils
import ee.nano.testsupport.today
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.usecase.GetMergedPollenDataUseCase
import ee.nano.domain.usecase.MergedPollen
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeMedicationRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisDataLoaderTest {

    @get:Rule
    val appLog = AppLogRule()

    private val dayMarks = FakeDayMarkRepository(
        symptomMarks = listOf(SymptomMark(date = "2026-05-03"), SymptomMark(date = "2026-05-04", targetUid = KID)),
    )
    private val diaryEntries = FakeDiaryEntryRepository(
        entries = listOf(DiaryEntry(id = 1, date = "2026-05-05"), DiaryEntry(id = 2, date = "2026-05-06", targetUid = KID)),
        dayMarks = dayMarks,
    )
    private val medications = FakeMedicationRepository(
        records = listOf(MedicationRecord(id = 1, name = "Zyrtec"), MedicationRecord(id = 2, name = "Nasonex", targetUid = KID)),
        entries = listOf(
            MedicationEntry(id = 1, medicationId = 1, startDate = "2026-05-02"),
            MedicationEntry(id = 2, medicationId = 2, startDate = "2026-05-08", targetUid = KID),
        ),
    )
    private val getMergedPollenData = mockk<GetMergedPollenDataUseCase>()
    private val uiState = MutableStateFlow(
        AnalysisDataUiState(startDate = START, endDate = END, selectedIndicatorIds = emptySet()),
    )
    private var showOwnData = true
    private var targetUid: String? = null
    private var monitored: Set<Long> = emptySet()

    private var roomReads = 0
    private val countedDayMarks = object : IDayMarkRepository by dayMarks {
        override suspend fun getMarkedDatesInRange(startDate: String, endDate: String, targetUid: String?): List<String> {
            roomReads++
            return dayMarks.getMarkedDatesInRange(startDate, endDate, targetUid)
        }
    }

    private fun countedReads(meds: IMedicationRepository) = object : IMedicationRepository by meds {
        override suspend fun getMedicationEntriesInRange(startDate: String, endDate: String, targetUid: String?): List<MedicationEntry> {
            roomReads++
            return meds.getMedicationEntriesInRange(startDate, endDate, targetUid)
        }
    }

    private fun TestScope.loader(meds: IMedicationRepository = medications) = AnalysisDataLoader(
        AnalysisOrchestrator(this),
        uiState,
        diaryEntries,
        countedDayMarks,
        countedReads(meds),
        getMergedPollenData,
        showOwnData = { showOwnData },
        activeTargetUid = { targetUid },
        monitoredSymptomIds = { monitored },
        today = { DateUtils.today() },
    )

    private suspend fun seedDiaryRows() {
        diaryEntries.insertDiarySymptom(DiarySymptom(1, 7, 4))
        diaryEntries.insertDiarySymptom(DiarySymptom(2, 8, 2))
        diaryEntries.insertAllergen(AllergenEntry(diaryEntryId = 1, name = "Kass", category = AllergenCategory.ANIMAL, severity = 3))
    }

    @Test
    fun `own data reads the owner's rows only`() = runTest {
        seedDiaryRows()

        loader().fetchData()
        advanceUntilIdle()

        val state = uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.loadFailed)
        assertEquals(setOf("2026-05-03"), state.symptomMarkedDates)
        assertEquals(mapOf("2026-05-05" to listOf(7L)), state.symptomIdsByDate)
        assertEquals(mapOf("2026-05-05" to 4), state.symptomSeverityByDate)
        assertEquals(listOf("Zyrtec"), state.medicationPeriods.map { it.medicationName })
        assertEquals(setOf("2026-05-03", "2026-05-05"), state.healthEventsByDate.keys)
    }

    @Test
    fun `a target person's rows replace the owner's`() = runTest {
        seedDiaryRows()
        targetUid = KID

        loader().fetchData()
        advanceUntilIdle()

        val state = uiState.value
        assertEquals(setOf("2026-05-04"), state.symptomMarkedDates)
        assertEquals(mapOf("2026-05-06" to listOf(8L)), state.symptomIdsByDate)
        assertEquals(listOf("Nasonex"), state.medicationPeriods.map { it.medicationName })
    }

    @Test
    fun `with own data hidden and no target only the child's in-range data counts`() = runTest {
        seedDiaryRows()
        showOwnData = false
        val loader = loader()

        loader.setExternalSymptomData(
            marks = listOf(SymptomMark(date = "2026-05-20"), SymptomMark(date = "2026-06-02")),
            entries = emptyList(),
            symptomIdsByDate = mapOf("2026-05-20" to listOf(9L), "2026-04-30" to listOf(9L)),
        )
        advanceUntilIdle()

        val state = uiState.value
        assertEquals(setOf("2026-05-20"), state.symptomMarkedDates)
        assertEquals(mapOf("2026-05-20" to listOf(9L)), state.symptomIdsByDate)
        assertTrue(state.medicationPeriods.isEmpty())
        assertEquals(0, roomReads)
    }

    @Test
    fun `a symptom filter without the marked day drops the marks and the other symptoms`() = runTest {
        seedDiaryRows()
        monitored = setOf(8L)
        val loader = loader()

        loader.fetchData()
        advanceUntilIdle()

        assertTrue(uiState.value.symptomMarkedDates.isEmpty())
        assertTrue(uiState.value.symptomIdsByDate.isEmpty())

        monitored = setOf(7L, MARKED_DAY_SYMPTOM_ID)
        loader.fetchData()
        advanceUntilIdle()

        assertEquals(setOf("2026-05-03"), uiState.value.symptomMarkedDates)
        assertEquals(mapOf("2026-05-05" to listOf(7L)), uiState.value.symptomIdsByDate)
    }

    @Test
    fun `the three medication layers merge newest first and drop synced courses outside the range`() = runTest {
        val loader = loader()

        loader.setOwnRemoteData(
            marks = emptyList(),
            medicationEntries = listOf(
                MedicationEntry(id = 50, medicationId = 50, startDate = "2026-05-15"),
                MedicationEntry(id = 51, medicationId = 50, startDate = "2026-04-01", endDate = "2026-04-20"),
            ),
            medicationRecords = listOf(MedicationRecord(id = 50, name = "Aerius")),
        )
        loader.setExternalMedicationData(
            entries = listOf(MedicationEntry(id = 60, medicationId = 60, startDate = "2026-04-25", endDate = "2026-05-01")),
            records = listOf(MedicationRecord(id = 60, name = "Allergodil")),
        )
        advanceUntilIdle()

        assertEquals(
            listOf("Aerius" to "2026-05-15", "Zyrtec" to "2026-05-02", "Allergodil" to "2026-04-25"),
            uiState.value.medicationPeriods.map { it.medicationName to it.startDate },
        )
    }

    private fun AnalysisDataLoader.seedParentWritten() = setOwnRemoteData(
        marks = listOf(SymptomMark(date = "2026-05-10")),
        medicationEntries = listOf(MedicationEntry(id = 50, medicationId = 50, startDate = "2026-05-15")),
        medicationRecords = listOf(MedicationRecord(id = 50, name = "Aerius")),
        diary = listOf(
            PlacedDiaryEntry(DiaryEntry(id = 98, date = "2026-05-11", createdAt = 50), allergens = listOf(AllergenEvent("Kask", 2))),
            PlacedDiaryEntry(DiaryEntry(id = 99, date = "2026-05-12", createdAt = 50), symptoms = listOf(DiarySymptom(99, 7, 3))),
        ),
    )

    @Test
    fun `the uploaded copy of a Room entry counts once, another phone's entry under the same id counts too`() = runTest {
        seedDiaryRows()
        val local = diaryEntries.getEntriesInRange(START, END, null).single { it.id == 1L }
        val loader = loader()

        loader.setOwnRemoteData(
            marks = emptyList(),
            medicationEntries = emptyList(),
            medicationRecords = emptyList(),
            diary = listOf(
                PlacedDiaryEntry(local, listOf(DiarySymptom(1, 7, 4)), listOf(AllergenEvent("Kass", 3, AllergenCategory.ANIMAL))),
                PlacedDiaryEntry(
                    local.copy(createdAt = local.createdAt + 1, date = "2026-05-07"),
                    listOf(DiarySymptom(1, 9, 2)),
                    listOf(AllergenEvent("Lepp", 1))
                ),
            ),
        )
        advanceUntilIdle()

        val state = uiState.value
        assertEquals(listOf(AllergenEvent("Kass", 3)), state.healthEventsByDate.getValue("2026-05-05").allergens)
        assertEquals(mapOf("2026-05-05" to listOf(7L), "2026-05-07" to listOf(9L)), state.symptomIdsByDate)
        assertEquals(listOf(AllergenEvent("Lepp", 1)), state.healthEventsByDate.getValue("2026-05-07").allergens)
    }

    @Test
    fun `a child account's parent-written data counts when Minu is on and no one else is the target`() = runTest {
        val loader = loader()

        loader.seedParentWritten()
        advanceUntilIdle()

        val state = uiState.value
        assertEquals(setOf("2026-05-03", "2026-05-10"), state.symptomMarkedDates)
        assertEquals(mapOf("2026-05-12" to listOf(7L)), state.symptomIdsByDate)
        assertEquals(mapOf("2026-05-12" to 3), state.symptomSeverityByDate)
        assertTrue("2026-05-11" in state.healthEventsByDate)
        assertEquals(listOf("Aerius", "Zyrtec"), state.medicationPeriods.map { it.medicationName })
    }

    @Test
    fun `a child account's parent-written data is hidden for another target and with Minu off`() = runTest {
        seedDiaryRows()
        targetUid = KID
        val loader = loader()

        loader.seedParentWritten()
        loader.fetchData()
        advanceUntilIdle()

        val state = uiState.value
        assertEquals(setOf("2026-05-04"), state.symptomMarkedDates)
        assertEquals(mapOf("2026-05-06" to listOf(8L)), state.symptomIdsByDate)
        assertEquals(mapOf("2026-05-06" to 2), state.symptomSeverityByDate)
        assertEquals(setOf("2026-05-04", "2026-05-06"), state.healthEventsByDate.keys)
        assertEquals(listOf("Nasonex"), state.medicationPeriods.map { it.medicationName })

        showOwnData = false
        targetUid = null
        loader.fetchData()
        advanceUntilIdle()

        assertTrue(uiState.value.symptomMarkedDates.isEmpty())
        assertTrue(uiState.value.symptomIdsByDate.isEmpty())
        assertTrue(uiState.value.symptomSeverityByDate.isEmpty())
        assertTrue(uiState.value.healthEventsByDate.isEmpty())
        assertTrue(uiState.value.medicationPeriods.isEmpty())
    }

    @Test
    fun `parent-written data that arrives while it is hidden is kept without a reload and shows once the gate opens`() = runTest {
        uiState.value = uiState.value.copy(selectedIndicatorIds = setOf(1))
        coEvery { getMergedPollenData.withMeasuredStatus(any(), any(), any(), any()) } returns MergedPollen(emptyList())
        showOwnData = false
        val loader = loader()

        loader.seedParentWritten()
        advanceUntilIdle()
        coVerify(exactly = 0) { getMergedPollenData.withMeasuredStatus(any(), any(), any(), any()) }

        showOwnData = true
        loader.fetchData()
        advanceUntilIdle()
        assertEquals(setOf("2026-05-03", "2026-05-10"), uiState.value.symptomMarkedDates)
    }

    @Test
    fun `a failed Room read falls back to empty and the rest of the load is published`() = runTest {
        val failing = object : IMedicationRepository by medications {
            override suspend fun getMedicationEntriesInRange(startDate: String, endDate: String, targetUid: String?): List<MedicationEntry> =
                throw IllegalStateException("database closed")
        }

        val loader = loader(failing)
        loader.setExternalMedicationData(
            entries = listOf(MedicationEntry(id = 60, medicationId = 60, startDate = "2026-05-12")),
            records = listOf(MedicationRecord(id = 60, name = "Allergodil")),
        )
        advanceUntilIdle()

        assertFalse(uiState.value.loadFailed)
        assertEquals(listOf("Allergodil"), uiState.value.medicationPeriods.map { it.medicationName })
        assertEquals(setOf("2026-05-03"), uiState.value.symptomMarkedDates)
    }

    @Test
    fun `a failed measured fetch keeps the load and tells the table and trend tabs why the pollen cells are empty`() = runTest {
        uiState.value = uiState.value.copy(selectedIndicatorIds = setOf(1))
        val failure = MeasuredPollenFailure(RemoteErrorKind.SERVER, sourceServer = true)
        val forecastRow = PollenMeasurement(measured = "2026-11-30 00:00:00", value = "0", station = 23, indicator = 1, isForecast = true)
        coEvery { getMergedPollenData.withMeasuredStatus(any(), any(), any(), any()) } returns MergedPollen(listOf(forecastRow), failure)
        val loader = loader()

        loader.fetchData()
        advanceUntilIdle()

        assertFalse(uiState.value.loadFailed)
        assertEquals(failure, uiState.value.measuredPollenFailure)
        assertEquals(listOf(forecastRow), uiState.value.measurements)

        coEvery { getMergedPollenData.withMeasuredStatus(any(), any(), any(), any()) } returns MergedPollen(emptyList())
        loader.fetchData()
        advanceUntilIdle()
        assertEquals(null, uiState.value.measuredPollenFailure)
    }

    @Test
    fun `a failed pollen fetch fails the load`() = runTest {
        uiState.value = uiState.value.copy(selectedIndicatorIds = setOf(1))
        coEvery { getMergedPollenData.withMeasuredStatus(any(), any(), any(), any()) } throws IllegalStateException("offline")
        val loader = loader()

        loader.fetchData()
        advanceUntilIdle()

        assertTrue(uiState.value.loadFailed)
        assertFalse(uiState.value.isLoading)
        assertEquals(1, appLog.count("AnalysisDataViewModel") { it.startsWith("analysis data load failed") })

        coEvery { getMergedPollenData.withMeasuredStatus(any(), any(), any(), any()) } returns MergedPollen(emptyList())
        loader.fetchData()
        advanceUntilIdle()
        assertFalse(uiState.value.loadFailed)
    }

    @Test
    fun `an own synced entry without symptoms or allergens still reloads, as the external entries did`() = runTest {
        uiState.value = uiState.value.copy(selectedIndicatorIds = setOf(1))
        coEvery { getMergedPollenData.withMeasuredStatus(any(), any(), any(), any()) } returns MergedPollen(emptyList())
        val loader = loader()
        loader.fetchData()
        advanceUntilIdle()
        coVerify(exactly = 1) { getMergedPollenData.withMeasuredStatus(any(), any(), any(), any()) }

        loader.setOwnRemoteData(
            emptyList(),
            emptyList(),
            emptyList(),
            diary = listOf(PlacedDiaryEntry(DiaryEntry(id = 90, date = "2026-05-08", createdAt = 50)))
        )
        advanceUntilIdle()

        coVerify(exactly = 2) { getMergedPollenData.withMeasuredStatus(any(), any(), any(), any()) }
    }

    @Test
    fun `the setters reload only when their data changes`() = runTest {
        uiState.value = uiState.value.copy(selectedIndicatorIds = setOf(1))
        coEvery { getMergedPollenData.withMeasuredStatus(any(), any(), any(), any()) } returns MergedPollen(emptyList())
        val loader = loader()
        val marks = listOf(SymptomMark(date = "2026-05-20"))
        val record = MedicationRecord(id = 60, name = "Allergodil")

        loader.setExternalSymptomData(marks, emptyList())
        advanceUntilIdle()
        loader.setExternalSymptomData(marks, emptyList())
        loader.setExternalMedicationData(emptyList(), emptyList())
        loader.clearOwnRemoteData()
        loader.setSyncedSymptomRecords(emptyList())
        advanceUntilIdle()
        coVerify(exactly = 1) { getMergedPollenData.withMeasuredStatus(any(), any(), any(), any()) }

        loader.setExternalMedicationData(emptyList(), listOf(record))
        advanceUntilIdle()
        coVerify(exactly = 2) { getMergedPollenData.withMeasuredStatus(any(), any(), any(), any()) }
    }

    private companion object {
        const val START = "2026-05-01"
        const val END = "2026-05-31"
        const val KID = "kid"
    }
}
