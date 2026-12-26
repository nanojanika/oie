package ee.nano.ui.analysis

import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.model.DateRange
import ee.nano.testsupport.NoForecastRepository
import ee.nano.testsupport.recordingAppLog
import ee.nano.testsupport.TestClock
import android.util.Log
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.HealthEvent
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.UserProfile
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.usecase.GetMergedPollenDataUseCase
import ee.nano.domain.usecase.MergedPollen
import ee.nano.testsupport.SeasonFixture
import ee.nano.testsupport.stubAndroidLog
import ee.nano.testsupport.unstubAndroidLog
import ee.nano.util.AppLanguage
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import ee.nano.testsupport.ExportCsv
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.repoFile
import ee.nano.testsupport.FakePendingCleanupRepository
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ee.nano.testsupport.analysisDataViewModel
import ee.nano.testsupport.selectedContextRepository
import java.nio.file.Files
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisDataViewModelTest {

    private val fixedClock = TestClock("2026-08-14T00:00:00Z")


    private class RecordingPollenRepository(private val fixture: SeasonFixture) : IPollenRepository {
        val requestedStations = mutableListOf<PollenStation>()
        override suspend fun getPollenData(range: String, station: PollenStation): List<PollenMeasurement> {
            requestedStations += station
            return fixture.pollen.map { it.copy(station = station.id) }
        }
        override suspend fun getPollenDataCustom(indicators: String, range: String, station: PollenStation) =
            getPollenData(range, station)
        override suspend fun getPollenDataForMonth(year: Int, month: Int, station: PollenStation) =
            getPollenData("", station)
    }

    private class Records {
        val symptomRecords = mutableListOf(SymptomRecord(id = 1, nameEt = "Testsümptom", icon = "🤒"))
        val entries = mutableListOf<DiaryEntry>()
        val diarySymptoms = mutableListOf<DiarySymptom>()
        val allergens = mutableListOf<AllergenEntry>()
        val symptomMarks = mutableListOf<SymptomMark>()
        val quickMarks = mutableListOf<QuickMark>()
        val medicationRecords = mutableListOf<MedicationRecord>()
        val medicationEntries = mutableListOf<MedicationEntry>()
        val takenLogs = mutableListOf<MedicationTakenLog>()

        fun entryIdsIn(start: String, end: String, uid: String?) =
            entries.filter { it.targetUid == uid && it.date in start..end }.map { it.id }.toSet()
    }

    private val dispatcher = StandardTestDispatcher()
    private val records = Records()
    private val medications = mockk<IMedicationRepository>()
    private val diaryEntries = mockk<IDiaryEntryRepository>()
    private val symptomCatalog = mockk<ISymptomCatalogRepository>()
    private val dayMarks = mockk<IDayMarkRepository>()
    private val pendingCleanups = FakePendingCleanupRepository()
    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val roles = FakeSyncRoles()
    private val personNames = mutableMapOf<String, String>()
    private val fixture = SeasonFixture.create()
    private val pollenRepo = RecordingPollenRepository(fixture)

    private val expectedMeasurementCount =
        fixture.pollen.count { it.indicator in INDICATORS && it.measured.take(10) in START..END }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        stubAndroidLog()
        every { profileStore.getSelectedStation() } returns PollenStation.TALLINN
        every { profileStore.showSymptomsFlow } returns MutableStateFlow(true)
        every { profileStore.getMonitoredSymptomIds() } returns emptySet()
        every { profileStore.profileFlow } returns MutableStateFlow(UserProfile(nickname = "Ann", avatar = "🦊"))
        every { profileStore.getPersonName(any()) } answers { personNames[firstArg<String?>()] }

        coEvery { symptomCatalog.getAllSymptomsOnce() } answers { records.symptomRecords.toList() }
        coEvery { dayMarks.getMarkedDatesInRange(any(), any(), any()) } answers {
            val (start, end, uid) = Triple(firstArg<String>(), secondArg<String>(), thirdArg<String?>())
            records.symptomMarks.filter { it.targetUid == uid && it.date in start..end }.map { it.date }
        }
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), any()) } answers {
            val (start, end, uid) = Triple(firstArg<String>(), secondArg<String>(), thirdArg<String?>())
            records.symptomMarks.filter { it.targetUid == uid && it.date in start..end }
        }
        coEvery { dayMarks.getQuickMarksInRange(any(), any(), any()) } answers {
            val (start, end, uid) = Triple(firstArg<String>(), secondArg<String>(), thirdArg<String?>())
            records.quickMarks.filter { it.targetUid == uid && it.date in start..end }
        }
        coEvery { diaryEntries.getEntriesInRange(any(), any(), any()) } answers {
            val (start, end, uid) = Triple(firstArg<String>(), secondArg<String>(), thirdArg<String?>())
            records.entries.filter { it.targetUid == uid && it.date in start..end }
        }
        coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), any()) } answers {
            val ids = records.entryIdsIn(firstArg(), secondArg(), thirdArg())
            records.diarySymptoms.filter { it.diaryEntryId in ids }
        }
        coEvery { diaryEntries.getAllergensInRange(any(), any(), any()) } answers {
            val ids = records.entryIdsIn(firstArg(), secondArg(), thirdArg())
            records.allergens.filter { it.diaryEntryId in ids }
        }
        coEvery { medications.getMedicationEntriesInRange(any(), any(), any()) } answers {
            val (start, end, uid) = Triple(firstArg<String>(), secondArg<String>(), thirdArg<String?>())
            records.medicationEntries.filter {
                it.targetUid == uid && it.startDate <= end && (it.endDate == null || it.endDate >= start)
            }
        }
        coEvery { medications.getAllMedicationEntriesOwn() } answers { records.medicationEntries.filter { it.targetUid == null } }
        coEvery { medications.getAllMedicationEntriesTarget(any()) } answers {
            records.medicationEntries.filter { it.targetUid == firstArg<String>() }
        }
        coEvery { medications.getAllMedicationsOnce(any()) } answers {
            records.medicationRecords.filter { it.targetUid == firstArg<String?>() }
        }
        coEvery { medications.getMedicationTakenLogsInRange(any(), any(), any()) } answers {
            val (start, end, uid) = Triple(firstArg<String>(), secondArg<String>(), thirdArg<String?>())
            val entryIds = records.medicationEntries.filter { it.targetUid == uid }.map { it.id }.toSet()
            records.takenLogs.filter { it.date in start..end && it.medicationEntryId in entryIds }
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unstubAndroidLog()
    }

    private fun realUseCase() = GetMergedPollenDataUseCase(pollenRepo, NoForecastRepository, fixedClock)

    private fun viewModel(useCase: GetMergedPollenDataUseCase = realUseCase(), contextRepo: ISelectedContextRepository = selectedContextRepository(profileStore)) =
        analysisDataViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, pendingCleanups = pendingCleanups, profileStore = profileStore, personCache = profileStore, sync = roles, clock = fixedClock, getMergedPollenData = useCase, contextRepo = contextRepo)

    private fun TestScope.loaded(
        useCase: GetMergedPollenDataUseCase = realUseCase(),
        indicators: Set<Int> = INDICATORS,
        contextRepo: ISelectedContextRepository = selectedContextRepository(profileStore)
    ): AnalysisDataViewModel {
        val vm = viewModel(useCase, contextRepo)
        vm.setIndicators(indicators)
        vm.setDateRange(START, END)
        advanceUntilIdle()
        return vm
    }

    private fun seedOwnRecords() = with(records) {
        symptomMarks += SymptomMark(id = 1, date = D2, targetUid = null, stationId = TARTU)
        symptomMarks += SymptomMark(id = 2, date = OUT_AFTER, targetUid = null)
        symptomMarks += SymptomMark(id = 3, date = D3, targetUid = DEP)
        entries += DiaryEntry(id = 1, date = D3, createdAt = 1, targetUid = null, stationId = KURESSAARE)
        entries += DiaryEntry(id = 2, date = OUT_AFTER, createdAt = 2, targetUid = null)
        entries += DiaryEntry(id = 3, date = D4, createdAt = 3, targetUid = DEP)
        diarySymptoms += DiarySymptom(diaryEntryId = 1, symptomId = 1, severity = 4)
        diarySymptoms += DiarySymptom(diaryEntryId = 1, symptomId = 2, severity = 2)
        diarySymptoms += DiarySymptom(diaryEntryId = 2, symptomId = 1, severity = 5)
        diarySymptoms += DiarySymptom(diaryEntryId = 3, symptomId = 1, severity = 3)
        allergens += AllergenEntry(id = 1, diaryEntryId = 1, name = "Kask", category = AllergenCategory.OTHER, severity = 3)
        allergens += AllergenEntry(id = 2, diaryEntryId = 2, name = "Tolm", category = AllergenCategory.DUST, severity = 5)
        medicationRecords += MedicationRecord(id = 1, name = "Testravim", createdAt = 0)
        medicationEntries += MedicationEntry(id = 1, medicationId = 1, startDate = D1, endDate = D5, createdAt = 0)
        medicationEntries += MedicationEntry(id = 2, medicationId = 1, startDate = OUT_AFTER, createdAt = 0)
    }

    private fun ownEntry(id: Long, date: String, symptoms: List<Pair<Long, Int?>> = emptyList(), allergens: List<AllergenEvent> = emptyList()) =
        PlacedDiaryEntry(DiaryEntry(id = id, date = date, createdAt = 50), symptoms.map { (symptomId, feeling) -> DiarySymptom(id, symptomId, feeling) }, allergens)

    private fun AnalysisDataUiState.recordFields() = listOf(
        symptomMarkedDates, symptomSeverityByDate, healthEventsByDate, medicationPeriods, symptomIdsByDate
    )

    private fun measurement(date: String, value: String) =
        PollenMeasurement(measured = "${date}T10:00:00Z", value = value, station = 23, indicator = 48)

    @Test
    fun `a successful fetch fills measurements and every record type for the range only`() = runTest {
        seedOwnRecords()
        val state = loaded().dataState.value

        assertFalse(state.isLoading)
        assertFalse(state.loadFailed)
        assertEquals(14, expectedMeasurementCount)
        assertEquals(expectedMeasurementCount, state.measurements.size)
        assertTrue(state.measurements.all { it.indicator in INDICATORS && it.measured.take(10) in START..END })
        assertEquals(setOf(D2), state.symptomMarkedDates)
        assertEquals(mapOf(D3 to 4), state.symptomSeverityByDate)
        assertEquals(mapOf(D3 to listOf(1L, 2L)), state.symptomIdsByDate)
        assertEquals(
            mapOf(
                D2 to HealthEvent(D2, hasMarkedDay = true),
                D3 to HealthEvent(D3, symptomSeverity = 4, symptomIds = listOf(1L, 2L), allergens = listOf(AllergenEvent("Kask", 3)))
            ),
            state.healthEventsByDate
        )
        assertEquals(listOf("Testravim" to D1), state.medicationPeriods.map { it.medicationName to it.startDate })
    }

    @Test
    fun `with no indicator selected pollen is never requested and records still load`() = runTest {
        seedOwnRecords()
        val vm = loaded(indicators = emptySet())

        val state = vm.dataState.value
        assertTrue(state.measurements.isEmpty())
        assertFalse(state.loadFailed)
        assertEquals(setOf(D2), state.symptomMarkedDates)
        assertEquals(mapOf(D3 to 4), state.symptomSeverityByDate)
        assertEquals(1, state.medicationPeriods.size)
        assertTrue(pollenRepo.requestedStations.isEmpty())

        vm.deselectAllIndicators()
        advanceUntilIdle()
        assertTrue(pollenRepo.requestedStations.isEmpty())
        assertEquals(setOf(D2), vm.dataState.value.symptomMarkedDates)
    }

    @Test
    fun `deselecting all indicators empties measurements without another pollen request`() = runTest {
        seedOwnRecords()
        val vm = loaded()
        val requests = pollenRepo.requestedStations.size
        assertEquals(expectedMeasurementCount, vm.dataState.value.measurements.size)

        vm.deselectAllIndicators()
        advanceUntilIdle()
        assertTrue(vm.dataState.value.measurements.isEmpty())
        assertEquals(requests, pollenRepo.requestedStations.size)
    }

    @Test
    fun `a failing pollen load sets loadFailed, logs, keeps the last data and recovers on retry`() = runTest { recordingAppLog { lines ->
        seedOwnRecords()
        val useCase = mockk<GetMergedPollenDataUseCase>()
        var fail = false
        var rows = listOf(measurement(D1, "5"))
        coEvery { useCase.withMeasuredStatus(any(), any(), any(), any()) } answers {
            if (fail) throw IllegalStateException("boom") else MergedPollen(rows)
        }
        val vm = loaded(useCase)
        val before = vm.dataState.value

        records.symptomMarks += SymptomMark(id = 40, date = D5)
        fail = true
        vm.fetchData()
        advanceUntilIdle()
        val failed = vm.dataState.value
        assertTrue(failed.loadFailed)
        assertFalse(failed.isLoading)
        assertEquals(listOf(measurement(D1, "5")), failed.measurements)
        assertEquals(setOf(D2), failed.symptomMarkedDates)
        assertEquals(before.recordFields(), failed.recordFields())
        assertTrue(lines.any { it.priority == Log.WARN && it.tag == "AnalysisDataViewModel" && it.error != null })

        fail = false
        rows = listOf(measurement(D2, "7"))
        vm.fetchData()
        advanceUntilIdle()
        val retried = vm.dataState.value
        assertFalse(retried.loadFailed)
        assertFalse(retried.isLoading)
        assertEquals(rows, retried.measurements)
        assertEquals(setOf(D2, D5), retried.symptomMarkedDates)
    } }

    @Test
    fun `a second fetch cancels the suspended first so only the second result lands`() = runTest {
        val useCase = mockk<GetMergedPollenDataUseCase>()
        val initial = listOf(measurement(D1, "9"))
        val first = listOf(measurement(D1, "1"))
        val second = listOf(measurement(D2, "2"))
        val gate = CompletableDeferred<List<PollenMeasurement>>()
        var firstCancelled = false
        var phase = 0
        coEvery { useCase.withMeasuredStatus(any(), any(), any(), any()) } coAnswers {
            when (phase) {
                0 -> MergedPollen(initial)
                1 -> try {
                    MergedPollen(gate.await())
                } catch (e: CancellationException) {
                    firstCancelled = true
                    throw e
                }
                else -> MergedPollen(second)
            }
        }
        val vm = loaded(useCase)
        assertEquals(initial, vm.dataState.value.measurements)

        phase = 1
        vm.fetchData()
        advanceUntilIdle()
        assertTrue("first fetch should be suspended", vm.dataState.value.isLoading)

        phase = 2
        vm.fetchData()
        advanceUntilIdle()
        assertTrue("the suspended first fetch was not cancelled", firstCancelled)
        gate.complete(first)
        advanceUntilIdle()

        val state = vm.dataState.value
        assertEquals(second, state.measurements)
        assertFalse(state.isLoading)
        assertFalse(state.loadFailed)
    }

    @Test
    fun `a large window opens at the 1_5x start zoom once and later keeps the user's zoom`() = runTest {
        val vm = loaded()
        vm.applyStartZoom(largeWindow = true)
        assertEquals(1.5f, vm.dataState.value.zoomLevel)

        vm.resetZoom()
        vm.applyStartZoom(largeWindow = true)
        assertEquals("a later visit keeps the user's 1.0", 1f, vm.dataState.value.zoomLevel)
    }

    @Test
    fun `a compact window keeps the zoom it has`() = runTest {
        val vm = loaded()
        vm.applyStartZoom(largeWindow = false)
        assertEquals(1f, vm.dataState.value.zoomLevel)
        assertEquals(2f, startZoom(2f, largeWindow = true))
    }

    @Test
    fun `a window that becomes large later still gets the start zoom once`() = runTest {
        val vm = loaded()
        vm.applyStartZoom(largeWindow = false)
        vm.applyStartZoom(largeWindow = true)
        assertEquals("the pane was maximised", 1.5f, vm.dataState.value.zoomLevel)

        vm.resetZoom()
        vm.applyStartZoom(largeWindow = false)
        vm.applyStartZoom(largeWindow = true)
        assertEquals("a second resize keeps the user's 1.0", 1f, vm.dataState.value.zoomLevel)
    }

    @Test
    fun `a load superseded during a room read stops there and makes no further reads`() = runTest {
        seedOwnRecords()
        val vm = loaded()
        val gate = CompletableDeferred<List<String>>()
        var firstCancelled = false
        var blockMarks = true
        var entryReads = 0
        coEvery { dayMarks.getMarkedDatesInRange(any(), any(), any()) } coAnswers {
            if (blockMarks) {
                blockMarks = false
                try {
                    gate.await()
                } catch (e: CancellationException) {
                    firstCancelled = true
                    throw e
                }
            } else listOf(D2)
        }
        coEvery { diaryEntries.getEntriesInRange(any(), any(), any()) } answers {
            entryReads++
            records.entries.filter { it.targetUid == thirdArg<String?>() && it.date in firstArg<String>()..secondArg<String>() }
        }

        vm.fetchData()
        advanceUntilIdle()
        assertEquals("the first load is suspended in the day-mark read", 0, entryReads)

        vm.fetchData()
        advanceUntilIdle()

        assertTrue(firstCancelled)
        assertEquals("only the second load read the diary", 1, entryReads)
        val state = vm.dataState.value
        assertEquals(setOf(D2), state.symptomMarkedDates)
        assertFalse(state.isLoading)
        assertFalse(state.loadFailed)
    }

    @Test
    fun `a throwing repository range query empties only that record type without flagging loadFailed`() = runTest {
        seedOwnRecords()
        coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), any()) } throws IllegalStateException("db")
        val state = loaded().dataState.value

        assertFalse(state.loadFailed)
        assertTrue(state.symptomSeverityByDate.isEmpty())
        assertTrue(state.symptomIdsByDate.isEmpty())
        assertEquals(setOf(D2), state.symptomMarkedDates)
        assertEquals(listOf(AllergenEvent("Kask", 3)), state.healthEventsByDate.getValue(D3).allergens)
        assertEquals(1, state.medicationPeriods.size)
        assertEquals(expectedMeasurementCount, state.measurements.size)
    }

    @Test
    fun `a linked child shows only the child's injected records and reads no own data from the repositories`() = runTest {
        seedOwnRecords()
        val vm = loaded()
        vm.setShowOwnData(false)
        vm.setExternalSymptomData(
            marks = listOf(SymptomMark(id = 80, date = D5), SymptomMark(id = 81, date = OUT_AFTER)),
            entries = listOf(DiaryEntry(id = 70, date = D3, createdAt = 0)),
            allergensByDate = mapOf(D3 to listOf(AllergenEvent("Lepp", 4)), OUT_AFTER to listOf(AllergenEvent("X", 1))),
            symptomIdsByDate = mapOf(D3 to listOf(1L), OUT_AFTER to listOf(9L)),
            diarySymptomsByDate = mapOf(D3 to listOf(DiarySymptom(70, 1, 5)), OUT_AFTER to listOf(DiarySymptom(71, 1, 1)))
        )
        vm.setExternalMedicationData(
            entries = listOf(MedicationEntry(id = 60, medicationId = 61, startDate = D2, endDate = D6, createdAt = 0)),
            records = listOf(MedicationRecord(id = 61, name = "Lapseravim", createdAt = 0))
        )
        advanceUntilIdle()
        clearMocks(medications, diaryEntries, dayMarks, symptomCatalog, answers = false)
        vm.fetchData()
        advanceUntilIdle()

        val state = vm.dataState.value
        assertEquals(setOf(D5), state.symptomMarkedDates)
        assertEquals(mapOf(D3 to 5), state.symptomSeverityByDate)
        assertEquals(mapOf(D3 to listOf(1L)), state.symptomIdsByDate)
        assertEquals(listOf(AllergenEvent("Lepp", 4)), state.healthEventsByDate.getValue(D3).allergens)
        assertEquals(listOf("Lapseravim"), state.medicationPeriods.map { it.medicationName })
        confirmVerified(medications, diaryEntries, dayMarks, symptomCatalog)
    }

    @Test
    fun `an active target uid routes all six fetch repository reads to that uid, even with own data off`() = runTest {
        seedOwnRecords()
        records.medicationRecords += MedicationRecord(id = 5, name = "Sõltlaseravim", targetUid = DEP, createdAt = 0)
        records.medicationEntries += MedicationEntry(id = 5, medicationId = 5, startDate = D3, targetUid = DEP, createdAt = 0)
        val vm = loaded()
        vm.setShowOwnData(false)
        vm.setActiveTargetUid(DEP)
        advanceUntilIdle()
        clearMocks(medications, diaryEntries, dayMarks, symptomCatalog, answers = false)
        vm.fetchData()
        advanceUntilIdle()

        val state = vm.dataState.value
        assertEquals(setOf(D3), state.symptomMarkedDates)
        assertEquals(mapOf(D4 to 3), state.symptomSeverityByDate)
        assertEquals(listOf("Sõltlaseravim"), state.medicationPeriods.map { it.medicationName })
        coVerify(exactly = 1) { dayMarks.getMarkedDatesInRange(START, END, DEP) }
        coVerify(exactly = 1) { diaryEntries.getEntriesInRange(START, END, DEP) }
        coVerify(exactly = 1) { diaryEntries.getAllergensInRange(START, END, DEP) }
        coVerify(exactly = 1) { diaryEntries.getDiarySymptomsInRange(START, END, DEP) }
        coVerify(exactly = 1) { medications.getMedicationEntriesInRange(START, END, DEP) }
        coVerify(exactly = 1) { medications.getAllMedicationsOnce(DEP) }
        confirmVerified(medications, diaryEntries, dayMarks, symptomCatalog)
    }

    @Test
    fun `own remote data merges with local, local wins a shared medication entry id`() = runTest {
        seedOwnRecords()
        val vm = loaded()
        vm.setOwnRemoteData(
            marks = listOf(SymptomMark(id = 9, date = D2), SymptomMark(id = 10, date = D5), SymptomMark(id = 11, date = OUT_AFTER)),
            medicationEntries = listOf(
                MedicationEntry(id = 1, medicationId = 1, startDate = D1, endDate = D7, createdAt = 0),
                MedicationEntry(id = 2, medicationId = 2, startDate = D4, createdAt = 0),
                MedicationEntry(id = 3, medicationId = 2, startDate = OUT_AFTER, createdAt = 0)
            ),
            medicationRecords = listOf(
                MedicationRecord(id = 1, name = "Testravim", createdAt = 0),
                MedicationRecord(id = 2, name = "Teineravim", createdAt = 0)
            ),
            diary = listOf(
                ownEntry(97, D3, symptoms = listOf(1L to null, 3L to null)),
                ownEntry(99, D5, symptoms = listOf(1L to 2), allergens = listOf(AllergenEvent("Kask", 2))),
                ownEntry(98, OUT_AFTER, symptoms = listOf(1L to 5))
            )
        )
        advanceUntilIdle()

        val state = vm.dataState.value
        assertEquals(setOf(D2, D5), state.symptomMarkedDates)
        assertEquals(mapOf(D3 to 4, D5 to 2), state.symptomSeverityByDate)
        assertEquals(listOf(1L, 2L, 3L), state.symptomIdsByDate.getValue(D3))
        assertEquals(listOf(AllergenEvent("Kask", 2)), state.healthEventsByDate.getValue(D5).allergens)
        assertEquals(
            listOf(Triple("Teineravim", D4, null), Triple("Testravim", D1, D5)),
            state.medicationPeriods.map { Triple(it.medicationName, it.startDate, it.endDate) }
        )
    }

    @Test
    fun `turning Minu off on a loaded view model hides the parent-written data`() = runTest {
        seedOwnRecords()
        val vm = loaded()
        vm.setOwnRemoteData(
            marks = listOf(SymptomMark(id = 10, date = D5)),
            medicationEntries = listOf(MedicationEntry(id = 2, medicationId = 2, startDate = D4, createdAt = 0)),
            medicationRecords = listOf(MedicationRecord(id = 2, name = "Teineravim", createdAt = 0)),
            diary = listOf(ownEntry(99, D4, symptoms = listOf(3L to 5), allergens = listOf(AllergenEvent("Lepp", 2))))
        )
        advanceUntilIdle()
        assertTrue(D5 in vm.dataState.value.symptomMarkedDates)
        assertTrue("Teineravim" in vm.dataState.value.medicationPeriods.map { it.medicationName })

        vm.setShowOwnData(false)
        advanceUntilIdle()

        val state = vm.dataState.value
        assertTrue(state.symptomMarkedDates.isEmpty())
        assertTrue(state.symptomSeverityByDate.isEmpty())
        assertTrue(state.symptomIdsByDate.isEmpty())
        assertTrue(state.healthEventsByDate.isEmpty())
        assertTrue(state.medicationPeriods.isEmpty())
    }

    @Test
    fun `clearing the own remote data drops it and leaves the local records`() = runTest {
        seedOwnRecords()
        val vm = loaded()
        val localOnly = vm.dataState.value.recordFields()
        vm.setOwnRemoteData(
            marks = listOf(SymptomMark(id = 10, date = D5)),
            medicationEntries = listOf(MedicationEntry(id = 2, medicationId = 2, startDate = D4, createdAt = 0)),
            medicationRecords = listOf(MedicationRecord(id = 2, name = "Teineravim", createdAt = 0)),
            diary = listOf(ownEntry(99, D4, symptoms = listOf(3L to 5), allergens = listOf(AllergenEvent("Lepp", 2))))
        )
        advanceUntilIdle()
        assertNotEquals(localOnly, vm.dataState.value.recordFields())

        vm.clearOwnRemoteData()
        advanceUntilIdle()
        assertEquals(localOnly, vm.dataState.value.recordFields())

        clearMocks(medications, diaryEntries, dayMarks, answers = false)
        vm.clearOwnRemoteData()
        advanceUntilIdle()
        coVerify(exactly = 0) { diaryEntries.getEntriesInRange(any(), any(), any()) }
    }

    @Test
    fun `a remote medication record sharing a local name maps to the local record and keeps its period`() = runTest {
        seedOwnRecords()
        val vm = loaded()
        vm.setOwnRemoteData(
            marks = emptyList(),
            medicationEntries = listOf(MedicationEntry(id = 4, medicationId = 3, startDate = D2, endDate = D3, createdAt = 0)),
            medicationRecords = listOf(MedicationRecord(id = 3, name = "Testravim", createdAt = 0))
        )
        advanceUntilIdle()

        assertEquals(
            listOf("Testravim" to D2, "Testravim" to D1),
            vm.dataState.value.medicationPeriods.map { it.medicationName to it.startDate }
        )
    }

    @Test
    fun `switching station fetches that station's pollen and leaves the records unchanged`() = runTest {
        seedOwnRecords()
        val vm = loaded()
        val before = vm.dataState.value
        assertTrue(before.measurements.all { it.station == PollenStation.TALLINN.id })

        vm.setStation(PollenStation.TARTU)
        advanceUntilIdle()

        val after = vm.dataState.value
        assertEquals(PollenStation.TARTU, pollenRepo.requestedStations.last())
        assertEquals(PollenStation.TARTU, after.selectedStation)
        assertEquals(expectedMeasurementCount, after.measurements.size)
        assertTrue(after.measurements.all { it.station == PollenStation.TARTU.id })
        assertEquals(before.recordFields(), after.recordFields())
    }

    @Test
    fun `the monitored symptoms are followed from the shared context`() = runTest {
        seedOwnRecords()
        val context = selectedContextRepository(profileStore)
        val vm = loaded(contextRepo = context)
        val gated = mapOf(D3 to HealthEvent(D3, symptomSeverity = 4, symptomIds = listOf(1L)))
        assertTrue("before the change other records count too", vm.dataState.value.healthEventsByDate != gated)

        context.updateContext(context.selectedContext.value.copy(monitoredSymptomIds = setOf(1L)))
        advanceUntilIdle()

        assertEquals(gated, vm.dataState.value.healthEventsByDate)
    }

    @Test
    fun `monitored symptoms without -1 exclude quick marks and local allergens from the chart data`() = runTest {
        seedOwnRecords()
        val vm = loaded()
        vm.setOwnRemoteData(listOf(SymptomMark(id = 10, date = D5)), emptyList(), emptyList())
        advanceUntilIdle()
        clearMocks(medications, diaryEntries, dayMarks, answers = false)

        vm.updateMonitoredSymptomIds(setOf(1L))
        advanceUntilIdle()
        val gated = vm.dataState.value
        assertTrue(gated.symptomMarkedDates.isEmpty())
        assertEquals(mapOf(D3 to HealthEvent(D3, symptomSeverity = 4, symptomIds = listOf(1L))), gated.healthEventsByDate)
        assertEquals(mapOf(D3 to 4), gated.symptomSeverityByDate)
        assertEquals(mapOf(D3 to listOf(1L)), gated.symptomIdsByDate)
        coVerify(exactly = 0) { dayMarks.getMarkedDatesInRange(any(), any(), any()) }
        coVerify(exactly = 0) { diaryEntries.getAllergensInRange(any(), any(), any()) }

        vm.updateMonitoredSymptomIds(setOf(1L, -1L))
        advanceUntilIdle()
        val restored = vm.dataState.value
        assertEquals(setOf(D2, D5), restored.symptomMarkedDates)
        assertEquals(
            mapOf(
                D2 to HealthEvent(D2, hasMarkedDay = true),
                D3 to HealthEvent(D3, symptomSeverity = 4, symptomIds = listOf(1L), allergens = listOf(AllergenEvent("Kask", 3))),
                D5 to HealthEvent(D5, hasMarkedDay = true)
            ),
            restored.healthEventsByDate
        )
    }

    @Test
    fun `the quick-mark gate drops local, own-remote and external allergens alike`() = runTest {
        seedOwnRecords()
        val vm = loaded()
        vm.setOwnRemoteData(emptyList(), emptyList(), emptyList(), diary = listOf(ownEntry(99, D5, allergens = listOf(AllergenEvent("Lepp", 2)))))
        vm.setExternalSymptomData(emptyList(), emptyList(), allergensByDate = mapOf(D6 to listOf(AllergenEvent("Kask", 4))))
        vm.updateMonitoredSymptomIds(setOf(1L))
        advanceUntilIdle()

        val events = vm.dataState.value.healthEventsByDate
        assertTrue(events.getValue(D3).allergens.isEmpty())
        assertFalse(D5 in events)
        assertFalse(D6 in events)

        vm.updateMonitoredSymptomIds(setOf(1L, -1L))
        advanceUntilIdle()
        val restored = vm.dataState.value.healthEventsByDate
        assertEquals(listOf(AllergenEvent("Lepp", 2)), restored.getValue(D5).allergens)
        assertEquals(listOf(AllergenEvent("Kask", 4)), restored.getValue(D6).allergens)
    }

    @Test
    fun `own-remote and external symptom ids are filtered by the monitored set like local ones`() = runTest {
        seedOwnRecords()
        val vm = loaded()
        vm.setOwnRemoteData(emptyList(), emptyList(), emptyList(), diary = listOf(ownEntry(99, D3, symptoms = listOf(1L to null, 3L to null))))
        vm.setExternalSymptomData(emptyList(), emptyList(), symptomIdsByDate = mapOf(D5 to listOf(3L), D6 to listOf(1L, 4L)))
        vm.updateMonitoredSymptomIds(setOf(1L))
        advanceUntilIdle()

        val ids = vm.dataState.value.symptomIdsByDate
        assertEquals(mapOf(D3 to listOf(1L), D6 to listOf(1L)), ids)
        assertFalse(D5 in vm.dataState.value.healthEventsByDate)
    }

    @Test
    fun `synced symptom records for the chart and table icons are kept in the state`() = runTest {
        val vm = loaded()
        val record = SymptomRecord(id = -2, nameEt = "Omasümptom", icon = "🧪", isCustom = true)

        vm.setSyncedSymptomRecords(listOf(record))
        advanceUntilIdle()

        assertEquals(listOf(record), vm.dataState.value.syncedSymptomRecords)
    }

    @Test
    fun `self export is one block, a shared-id quick mark appears once as the mirror copy and locations come from each record`() = runTest {
        with(records) {
            symptomMarks += SymptomMark(id = 1, date = D2, stationId = TARTU)
            entries += DiaryEntry(id = 1, date = D3, createdAt = 1, stationId = KURESSAARE)
            diarySymptoms += DiarySymptom(diaryEntryId = 1, symptomId = 1, severity = 4)
            quickMarks += QuickMark(id = 10, date = D4, icon = "🤧", createdAt = 1, stationId = TARTU)
            medicationRecords += MedicationRecord(id = 1, name = "Testravim", createdAt = 0)
            medicationEntries += MedicationEntry(id = 1, medicationId = 1, startDate = D1, endDate = D2, createdAt = 0)
            takenLogs += MedicationTakenLog(id = 1, medicationEntryId = 1, date = D2, takenAt = 0)
            quickMarks += QuickMark(id = 50, date = D6, icon = "🤧", createdAt = 1, targetUid = DEP)
            medicationRecords += MedicationRecord(id = 5, name = "Sõltlaseravim", targetUid = DEP, createdAt = 0)
            medicationEntries += MedicationEntry(id = 5, medicationId = 5, startDate = D1, targetUid = DEP, createdAt = 0)
            takenLogs += MedicationTakenLog(id = 5, medicationEntryId = 5, date = D3, takenAt = 0)
        }
        val sync = syncState(
            remoteOwnQuickMarks = listOf(
                QuickMark(id = 10, date = D4, icon = "😷", createdAt = 1, stationId = PARNU),
                QuickMark(id = 11, date = D5, timeSlot = TimeSlot.HOURLY, hour = 14, icon = "😴", createdAt = 2, stationId = PARNU),
                QuickMark(id = 12, date = OUT_AFTER, icon = "🤧", createdAt = 3)
            )
        )
        val vm = loaded()

        val event = export(vm, setOf("self"), sync, CsvExportAction.SAVE)
        assertTrue(event is CsvExportEvent.Save)
        assertEquals("pollen-export-ann-$START-$END.csv", event.payload.fileName)
        val csv = ExportCsv.parse(event.payload.csv)
        assertEquals(listOf(ANN), csv.people())
        assertEquals(7, csv.rows.size)
        assertEquals("😷 Full day", csv.cell(D4, "$ANN - Quick marks"))
        assertEquals("😴 Hour 14:00", csv.cell(D5, "$ANN - Quick marks"))
        assertEquals("", csv.cell(D6, "$ANN - Quick marks"))
        assertEquals("Yes", csv.cell(D2, "$ANN - Marked day"))
        assertEquals("🤒 Testsümptom", csv.cell(D3, "$ANN - Symptoms"))
        assertEquals("Testravim", csv.cell(D2, "$ANN - Medication taken"))
        assertEquals("", csv.cell(D3, "$ANN - Medication taken"))
        assertEquals("", csv.cell(D1, "$ANN - Location"))
        assertEquals("Tartu", csv.cell(D2, "$ANN - Location"))
        assertEquals("Kuressaare", csv.cell(D3, "$ANN - Location"))
        assertEquals("Pärnu", csv.cell(D4, "$ANN - Location"))
        assertEquals("Pärnu", csv.cell(D5, "$ANN - Location"))
        assertEquals("", csv.cell(D6, "$ANN - Location"))
    }

    @Test
    fun `self export merges Room and own-namespace diary entries and day marks by id, the mirror copy wins`() = runTest {
        with(records) {
            symptomMarks += SymptomMark(id = 1, date = D2, stationId = TARTU)
            entries += DiaryEntry(id = 1, date = D3, createdAt = 1, stationId = KURESSAARE)
            diarySymptoms += DiarySymptom(diaryEntryId = 1, symptomId = 1, severity = 5)
            allergens += AllergenEntry(id = 1, diaryEntryId = 1, name = "Kask", category = AllergenCategory.OTHER, severity = 3)
            symptomMarks += SymptomMark(id = 3, date = D3, stationId = JOHVI)
            entries += DiaryEntry(id = 2, date = D5, createdAt = 2, stationId = TARTU)
            allergens += AllergenEntry(id = 2, diaryEntryId = 2, name = "Tolm", category = AllergenCategory.DUST, severity = 1)
        }
        val sync = syncState(
            remoteOwnSymptomMarks = listOf(SymptomMark(id = 1, date = D2, stationId = PARNU)),
            remoteOwnDiaryDetails = listOf(
                DiaryEntryWithDetails(
                    DiaryEntry(id = 1, date = D3, createdAt = 1, stationId = JOHVI),
                    listOf(DiarySymptom(1, 1, 4)),
                    listOf(AllergenEntry(id = 1, diaryEntryId = 1, name = "Kask", category = AllergenCategory.OTHER, severity = 5))
                )
            )
        )
        val vm = loaded()

        val csv = ExportCsv.parse(export(vm, setOf("self"), sync).payload.csv)
        assertEquals("Yes", csv.cell(D2, "$ANN - Marked day"))
        assertEquals("Pärnu", csv.cell(D2, "$ANN - Location"))
        assertEquals("Kask (5/5)", csv.cell(D3, "$ANN - Allergens"))
        assertEquals("Yes (4/5)", csv.cell(D3, "$ANN - Symptom"))
        assertEquals("Jõhvi", csv.cell(D3, "$ANN - Location"))
        assertEquals("Tolm (1/5)", csv.cell(D5, "$ANN - Allergens"))
        assertEquals("Tartu", csv.cell(D5, "$ANN - Location"))
    }

    @Test
    fun `a record another device moved across the range edge follows its mirror copy`() = runTest {
        with(records) {
            quickMarks += QuickMark(id = 10, date = D4, icon = "🤧", createdAt = 1, stationId = TARTU)
            symptomMarks += SymptomMark(id = 5, date = OUT_AFTER, stationId = TARTU, targetUid = DEP)
        }
        val self = syncState(
            remoteOwnQuickMarks = listOf(QuickMark(id = 10, date = OUT_AFTER, icon = "🤧", createdAt = 1, stationId = TARTU))
        )
        val dependent = syncState(
            names = mapOf(DEP to "Dep"),
            dependentSymptomMarks = mapOf(DEP to listOf(SymptomMark(id = 5, date = D6, stationId = PARNU, targetUid = DEP)))
        )
        val vm = loaded()

        val own = ExportCsv.parse(export(vm, setOf("self"), self).payload.csv)
        assertEquals("", own.cell(D4, "$ANN - Quick marks"))
        assertEquals("", own.cell(D4, "$ANN - Location"))
        val dep = ExportCsv.parse(export(vm, setOf("dependent:$DEP"), dependent).payload.csv)
        assertEquals("Yes", dep.cell(D6, "Dep - Marked day"))
        assertEquals("Pärnu", dep.cell(D6, "Dep - Location"))
    }

    @Test
    fun `a diary merge still pending remotely keeps the Room survivor and drops the mirror loser`() = runTest {
        with(records) {
            entries += DiaryEntry(id = 1, date = D3, createdAt = 1, stationId = KURESSAARE)
            allergens += AllergenEntry(id = 1, diaryEntryId = 1, name = "Kask", category = AllergenCategory.OTHER, severity = 3)
        }
        pendingCleanups.insertPendingRemoteCleanup(PendingRemoteCleanup(id = 1, kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 9, survivorId = 1))
        pendingCleanups.insertPendingRemoteCleanup(PendingRemoteCleanup(id = 2, kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 7, survivorId = 8, targetUid = DEP))
        val sync = syncState(
            remoteOwnDiaryDetails = listOf(
                DiaryEntryWithDetails(DiaryEntry(id = 1, date = D3, createdAt = 1, stationId = JOHVI), emptyList(),
                    listOf(AllergenEntry(id = 1, diaryEntryId = 1, name = "Kask", category = AllergenCategory.OTHER, severity = 1))),
                DiaryEntryWithDetails(DiaryEntry(id = 9, date = D3, createdAt = 2, stationId = JOHVI), emptyList(),
                    listOf(AllergenEntry(id = 9, diaryEntryId = 9, name = "Lepp", category = AllergenCategory.OTHER, severity = 2))),
                DiaryEntryWithDetails(DiaryEntry(id = 7, date = D5, createdAt = 3, stationId = PARNU), emptyList(),
                    listOf(AllergenEntry(id = 7, diaryEntryId = 7, name = "Tolm", category = AllergenCategory.DUST, severity = 4)))
            )
        )
        val vm = loaded()

        val csv = ExportCsv.parse(export(vm, setOf("self"), sync).payload.csv)
        assertEquals("Kask (3/5)", csv.cell(D3, "$ANN - Allergens"))
        assertEquals("Kuressaare", csv.cell(D3, "$ANN - Location"))
        assertEquals("Tolm (4/5)", csv.cell(D5, "$ANN - Allergens"))
    }

    @Test
    fun `self export shows a medication entry and taken log shared by Room and remote once`() = runTest {
        with(records) {
            medicationRecords += MedicationRecord(id = 1, name = "Testravim", createdAt = 0)
            medicationEntries += MedicationEntry(id = 1, medicationId = 1, startDate = D1, endDate = D3, createdAt = 0)
            takenLogs += MedicationTakenLog(id = 1, medicationEntryId = 1, date = D2, takenAt = 0)
        }
        val sync = syncState(
            remoteOwnMedicationEntries = records.medicationEntries.toList(),
            remoteOwnMedicationRecords = records.medicationRecords.toList(),
            remoteOwnMedicationTakenLogs = records.takenLogs.toList()
        )
        val vm = loaded()

        val csv = ExportCsv.parse(export(vm, setOf("self"), sync).payload.csv)
        assertEquals("Testravim 01.06.2026–03.06.2026 Active", csv.cell(D2, "$ANN - Medication periods"))
        assertEquals("Testravim", csv.cell(D2, "$ANN - Medication taken"))
    }

    @Test
    fun `self export merges an adopted course and its uploaded taken log by their canonical id, the mirror copy wins`() = runTest {
        with(records) {
            medicationRecords += MedicationRecord(id = 1, name = "Testravim", createdAt = 0)
            medicationEntries += MedicationEntry(id = 5, medicationId = 1, startDate = D1, endDate = D3, remoteId = 100, createdAt = 0)
            takenLogs += MedicationTakenLog(id = 7, medicationEntryId = 5, date = D2, takenAt = 0)
        }
        val sync = syncState(
            remoteOwnMedicationEntries = listOf(MedicationEntry(id = 100, medicationId = 9, startDate = D1, endDate = D4, createdAt = 0)),
            remoteOwnMedicationRecords = listOf(MedicationRecord(id = 9, name = "Testravim", createdAt = 0)),
            remoteOwnMedicationTakenLogs = listOf(
                MedicationTakenLog(id = 555, medicationEntryId = 100, date = D2, takenAt = 0),
                MedicationTakenLog(id = 556, medicationEntryId = 100, date = D3, takenAt = 0)
            )
        )
        val vm = loaded()

        val csv = ExportCsv.parse(export(vm, setOf("self"), sync).payload.csv)
        assertEquals("Testravim 01.06.2026–04.06.2026 Active", csv.cell(D2, "$ANN - Medication periods"))
        assertEquals("Testravim 01.06.2026–04.06.2026 Active", csv.cell(D4, "$ANN - Medication periods"))
        assertEquals("Testravim", csv.cell(D2, "$ANN - Medication taken"))
        assertEquals("Testravim", csv.cell(D3, "$ANN - Medication taken"))
        assertEquals("", csv.cell(D4, "$ANN - Medication taken"))
    }

    @Test
    fun `a failing repository read during export emits a failure event and logs it`() = runTest { recordingAppLog { lines ->
        val vm = loaded()
        coEvery { medications.getMedicationTakenLogsInRange(any(), any(), any()) } throws IllegalStateException("db closed")

        val event = exportEvent(vm, setOf("self"), syncState())

        assertEquals(CsvExportEvent.Failed, event)
        assertTrue(lines.any { it.message == "csv export failed" && it.error is IllegalStateException })
    } }

    @Test
    fun `an export finished while nobody collects reaches the next collector once`() = runTest {
        val vm = loaded()
        vm.exportCsv(CsvExportAction.SHARE, AppLanguage.EN, setOf("self"))
        advanceUntilIdle()

        val event = withTimeout(5_000) { vm.csvExportEvent.first() }
        assertTrue(event is CsvExportEvent.Share)
        val next = async { vm.csvExportEvent.first() }
        runCurrent()
        assertFalse(next.isCompleted)
        next.cancel()
    }

    @Test
    fun `an export nobody collected for longer than the event lifetime is dropped, a newer one still arrives`() = runTest {
        val clock = TestClock("2026-08-14T00:00:00Z")
        val vm = analysisDataViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, pendingCleanups = pendingCleanups, profileStore = profileStore, personCache = profileStore, sync = roles, clock = clock, getMergedPollenData = realUseCase())
        advanceUntilIdle()
        vm.exportCsv(CsvExportAction.SHARE, AppLanguage.EN, setOf("self"))
        advanceUntilIdle()

        clock.now = clock.now + (EXPORT_EVENT_TTL_MS + 1).milliseconds
        val stale = async { vm.csvExportEvent.first() }
        runCurrent()
        assertFalse(stale.isCompleted)
        stale.cancel()

        vm.exportCsv(CsvExportAction.SAVE, AppLanguage.EN, setOf("self"))
        advanceUntilIdle()
        assertTrue(withTimeout(5_000) { vm.csvExportEvent.first() } is CsvExportEvent.Save)
    }

    @Test
    fun `the export renders through the injected use case in the requested language`() = runTest {
        val exportCsvUseCase = mockk<ExportCsvUseCase>()
        every { exportCsvUseCase.invoke(any(), any()) } returns "stub\n"
        val vm = analysisDataViewModel(diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, pendingCleanups = pendingCleanups, profileStore = profileStore, personCache = profileStore, sync = roles, clock = fixedClock, getMergedPollenData = realUseCase(), exportCsvUseCase = exportCsvUseCase)
        advanceUntilIdle()

        val payload = export(vm, setOf("self"), syncState()).payload

        assertEquals("stub\n", payload.csv)
        verify(exactly = 1) { exportCsvUseCase.invoke(any(), AppLanguage.EN) }
    }

    @Test
    fun `a winning mirror course whose medication has not synced keeps the Room copy's medication`() = runTest {
        with(records) {
            medicationRecords += MedicationRecord(id = 1, name = "Testravim", createdAt = 0)
            medicationEntries += MedicationEntry(id = 1, medicationId = 1, startDate = D1, endDate = D2, createdAt = 0)
        }
        val sync = syncState(
            remoteOwnMedicationEntries = listOf(MedicationEntry(id = 1, medicationId = 9, startDate = D1, endDate = D3, createdAt = 0))
        )
        val vm = loaded()

        val csv = ExportCsv.parse(export(vm, setOf("self"), sync).payload.csv)
        assertEquals("Testravim 01.06.2026–03.06.2026 Active", csv.cell(D3, "$ANN - Medication periods"))
    }

    @Test
    fun `self export reads every remote diary entry of a day`() = runTest {
        val sync = syncState(
            remoteOwnDiaryDetails = listOf(
                DiaryEntryWithDetails(
                    DiaryEntry(id = 1, date = D3, createdAt = 1),
                    listOf(DiarySymptom(1, 1, 3)),
                    listOf(AllergenEntry(id = 1, diaryEntryId = 1, name = "Kask", category = AllergenCategory.OTHER, severity = 3))
                ),
                DiaryEntryWithDetails(
                    DiaryEntry(id = 2, date = D3, createdAt = 2),
                    emptyList(),
                    listOf(AllergenEntry(id = 2, diaryEntryId = 2, name = "Lepp", category = AllergenCategory.OTHER, severity = 2))
                )
            )
        )
        val vm = loaded()

        val csv = ExportCsv.parse(export(vm, setOf("self"), sync).payload.csv)
        assertEquals("🤒 Testsümptom", csv.cell(D3, "$ANN - Symptoms"))
        assertEquals("Kask (3/5); Lepp (2/5)", csv.cell(D3, "$ANN - Allergens"))
    }

    @Test
    fun `child export is named after the child and reads only that child's flows`() = runTest {
        with(records) {
            symptomMarks += SymptomMark(id = 1, date = D6)
            quickMarks += QuickMark(id = 1, date = D6, icon = "🤧", createdAt = 1)
        }
        val sync = childSync()
        val vm = loaded()

        val event = export(vm, setOf("child:kid"), sync, CsvExportAction.SHARE)
        assertTrue(event is CsvExportEvent.Share)
        val csv = ExportCsv.parse(event.payload.csv)
        assertEquals(listOf("Kid"), csv.people())
        assertEquals("Yes", csv.cell(D2, "Kid - Marked day"))
        assertEquals("No", csv.cell(D3, "Kid - Marked day"))
        assertEquals("No", csv.cell(D6, "Kid - Marked day"))
        assertEquals("🤒 Testsümptom", csv.cell(D3, "Kid - Symptoms"))
        assertEquals("Lepp (2/5)", csv.cell(D3, "Kid - Allergens"))
        assertEquals("🤧 Morning", csv.cell(D4, "Kid - Quick marks"))
        assertEquals("", csv.cell(D6, "Kid - Quick marks"))
        assertEquals("Lapseravim 01.06.2026–03.06.2026 Active", csv.cell(D2, "Kid - Medication periods"))
        assertEquals("", csv.cell(D4, "Kid - Medication periods"))
        assertEquals("Lapseravim", csv.cell(D2, "Kid - Medication taken"))
        for (date in listOf(D1, D3, D4, D5, D6, D7)) assertEquals("", csv.cell(date, "Kid - Medication taken"))
        assertEquals("Jõhvi", csv.cell(D2, "Kid - Location"))
        assertEquals("Tartu", csv.cell(D3, "Kid - Location"))
        assertEquals("Pärnu", csv.cell(D4, "Kid - Location"))
        assertEquals("", csv.cell(D6, "Kid - Location"))
    }

    @Test
    fun `child export reads every diary entry of a day`() = runTest {
        val sync = syncState(
            names = mapOf("kid" to "Kid"),
            childrenDiaryDetails = mapOf("kid" to listOf(
                DiaryEntryWithDetails(
                    DiaryEntry(id = 1, date = D3, createdAt = 1),
                    listOf(DiarySymptom(1, 1, 3)),
                    listOf(AllergenEntry(id = 1, diaryEntryId = 1, name = "Kask", category = AllergenCategory.OTHER, severity = 3))
                ),
                DiaryEntryWithDetails(
                    DiaryEntry(id = 2, date = D3, createdAt = 2),
                    emptyList(),
                    listOf(AllergenEntry(id = 2, diaryEntryId = 2, name = "Lepp", category = AllergenCategory.OTHER, severity = 2))
                )
            ))
        )
        val vm = loaded()

        val csv = ExportCsv.parse(export(vm, setOf("child:kid"), sync).payload.csv)
        assertEquals("🤒 Testsümptom", csv.cell(D3, "Kid - Symptoms"))
        assertEquals("Kask (3/5); Lepp (2/5)", csv.cell(D3, "Kid - Allergens"))
    }

    @Test
    fun `child export names the child's symptoms by their synced record and prints the highest rated feeling`() = runTest {
        val custom = SymptomRecord(id = 77, nameEt = "Omasümptom", icon = "🧪", isCustom = true)
        val childsOwnTest = SymptomRecord(id = 42, nameEt = "Testsümptom", icon = "🤒")
        val sync = syncState(
            names = mapOf("kid" to "Kid"),
            childrenSymptomMarks = mapOf("kid" to listOf(SymptomMark(id = 1, date = D3), SymptomMark(id = 2, date = D4))),
            childrenDiaryDetails = mapOf("kid" to listOf(
                DiaryEntryWithDetails(
                    DiaryEntry(id = 1, date = D3, createdAt = 1),
                    listOf(DiarySymptom(1, 77, 3), DiarySymptom(1, 42, 5)),
                    emptyList(),
                    listOf(custom, childsOwnTest)
                ),
                DiaryEntryWithDetails(DiaryEntry(id = 2, date = D4, createdAt = 2), listOf(DiarySymptom(2, 42, null)), emptyList(), listOf(childsOwnTest))
            ))
        )
        val vm = loaded()
        vm.updateMonitoredSymptomIds(setOf(1L))
        advanceUntilIdle()

        val csv = ExportCsv.parse(export(vm, setOf("child:kid"), sync).payload.csv)
        assertEquals("🤒 Testsümptom", csv.cell(D3, "Kid - Symptoms"))
        assertEquals("Yes (5/5)", csv.cell(D3, "Kid - Symptom"))
        assertEquals("Yes", csv.cell(D4, "Kid - Symptom"))

        vm.updateMonitoredSymptomIds(emptySet())
        advanceUntilIdle()
        val all = ExportCsv.parse(export(vm, setOf("child:kid"), sync).payload.csv)
        assertEquals("🧪 Omasümptom; 🤒 Testsümptom", all.cell(D3, "Kid - Symptoms"))
    }

    @Test
    fun `dependent export de-duplicates Room and remote rows by id, the mirror copy wins, and takes locations from both`() = runTest {
        with(records) {
            symptomMarks += SymptomMark(id = 5, date = D2, targetUid = DEP, stationId = TARTU)
            entries += DiaryEntry(id = 7, date = D3, createdAt = 1, targetUid = DEP, stationId = KURESSAARE)
            diarySymptoms += DiarySymptom(diaryEntryId = 7, symptomId = 1, severity = 4)
            allergens += AllergenEntry(id = 1, diaryEntryId = 7, name = "Kask", category = AllergenCategory.OTHER, severity = 3)
            quickMarks += QuickMark(id = 20, date = D5, icon = "🤧", createdAt = 1, targetUid = DEP, stationId = TARTU)
            quickMarks += QuickMark(id = 30, date = D7, icon = "🤧", createdAt = 1)
        }
        val sync = syncState(
            names = mapOf(DEP to "Dep"),
            dependentSymptomMarks = mapOf(DEP to listOf(
                SymptomMark(id = 5, date = D2, targetUid = DEP, stationId = PARNU),
                SymptomMark(id = 6, date = D4, targetUid = DEP, stationId = PARNU)
            )),
            dependentDiaryDetails = mapOf(DEP to listOf(
                DiaryEntryWithDetails(
                    DiaryEntry(id = 7, date = D3, createdAt = 1, targetUid = DEP, stationId = JOHVI),
                    listOf(DiarySymptom(7, 1, 4)),
                    listOf(AllergenEntry(id = 1, diaryEntryId = 7, name = "Kask", category = AllergenCategory.OTHER, severity = 5))
                ),
                DiaryEntryWithDetails(DiaryEntry(id = 8, date = D6, createdAt = 2, targetUid = DEP, stationId = JOHVI), emptyList(), emptyList())
            )),
            dependentQuickMarks = mapOf(DEP to listOf(
                QuickMark(id = 20, date = D5, icon = "😷", createdAt = 1, targetUid = DEP, stationId = PARNU),
                QuickMark(id = 21, date = D5, timeSlot = TimeSlot.HOURLY, hour = 14, icon = "😴", createdAt = 2, targetUid = DEP, stationId = PollenStation.TALLINN.id)
            ))
        )
        val vm = loaded()

        val csv = ExportCsv.parse(export(vm, setOf("dependent:$DEP"), sync).payload.csv)
        assertEquals(listOf("Dep"), csv.people())
        assertEquals("😷 Full day; 😴 Hour 14:00", csv.cell(D5, "Dep - Quick marks"))
        assertEquals("", csv.cell(D7, "Dep - Quick marks"))
        assertEquals("🤒 Testsümptom", csv.cell(D3, "Dep - Symptoms"))
        assertEquals("Kask (5/5)", csv.cell(D3, "Dep - Allergens"))
        assertEquals("Yes", csv.cell(D2, "Dep - Marked day"))
        assertEquals("Yes", csv.cell(D4, "Dep - Marked day"))
        assertEquals("Pärnu", csv.cell(D2, "Dep - Location"))
        assertEquals("Jõhvi", csv.cell(D3, "Dep - Location"))
        assertEquals("Pärnu", csv.cell(D4, "Dep - Location"))
        assertEquals("Pärnu; Tallinn", csv.cell(D5, "Dep - Location"))
        assertEquals("Jõhvi", csv.cell(D6, "Dep - Location"))
        assertEquals("", csv.cell(D7, "Dep - Location"))
    }

    @Test
    fun `dependent export merges Room and synced medications by id, the mirror copy wins`() = runTest {
        with(records) {
            medicationRecords += MedicationRecord(id = 5, name = "Sõltlaseravim", targetUid = DEP, createdAt = 0)
            medicationEntries += MedicationEntry(id = 5, medicationId = 5, startDate = D2, endDate = D4, targetUid = DEP, createdAt = 0)
            takenLogs += MedicationTakenLog(id = 5, medicationEntryId = 5, date = D3, takenAt = 0)
            medicationRecords += MedicationRecord(id = 1, name = "Testravim", createdAt = 0)
            medicationEntries += MedicationEntry(id = 1, medicationId = 1, startDate = D1, endDate = D7, createdAt = 0)
            takenLogs += MedicationTakenLog(id = 1, medicationEntryId = 1, date = D3, takenAt = 0)
        }
        val vm = loaded()

        val roomOnly = ExportCsv.parse(export(vm, setOf("dependent:$DEP"), syncState(names = mapOf(DEP to "Dep"))).payload.csv)
        assertEquals("Sõltlaseravim 02.06.2026–04.06.2026 Active", roomOnly.cell(D3, "Dep - Medication periods"))
        assertEquals("Sõltlaseravim", roomOnly.cell(D3, "Dep - Medication taken"))
        assertEquals("", roomOnly.cell(D1, "Dep - Medication periods"))

        val sync = syncState(
            names = mapOf(DEP to "Dep"),
            dependentMedicationEntries = mapOf(DEP to listOf(
                MedicationEntry(id = 5, medicationId = 5, startDate = D2, endDate = D3, targetUid = DEP, createdAt = 0),
                MedicationEntry(id = 6, medicationId = 5, startDate = D6, endDate = null, targetUid = DEP, createdAt = 0)
            )),
            dependentMedicationRecords = mapOf(DEP to listOf(MedicationRecord(id = 5, name = "Sõltlaseravim", targetUid = DEP, createdAt = 0))),
            dependentMedicationTakenLogs = mapOf(DEP to listOf(
                MedicationTakenLog(id = 900, medicationEntryId = 5, date = D3, takenAt = 0),
                MedicationTakenLog(id = 901, medicationEntryId = 6, date = D6, takenAt = 0)
            ))
        )
        val merged = ExportCsv.parse(export(vm, setOf("dependent:$DEP"), sync).payload.csv)
        assertEquals("Sõltlaseravim 02.06.2026–03.06.2026 Active", merged.cell(D3, "Dep - Medication periods"))
        assertEquals("", merged.cell(D4, "Dep - Medication periods"))
        assertEquals("Sõltlaseravim 06.06.2026–ongoing Planned", merged.cell(D6, "Dep - Medication periods"))
        assertEquals("Sõltlaseravim", merged.cell(D3, "Dep - Medication taken"))
        assertEquals("Sõltlaseravim", merged.cell(D6, "Dep - Medication taken"))
    }

    @Test
    fun `multi-person export writes one block per selected key in selection order`() = runTest {
        val vm = loaded()
        val event = export(vm, linkedSetOf("self", "child:kid"), childSync())

        val csv = ExportCsv.parse(event.payload.csv)
        assertEquals(listOf(ANN, "Kid"), csv.people())
        assertEquals(3 + INDICATORS.size + 8 + 9, csv.header.size)
        assertEquals(listOf("Kid - Allergens"), csv.header.filter { it.endsWith(" - Allergens") })
        assertEquals("pollen-export-2-people-$START-$END.csv", event.payload.fileName)
        assertEquals("🤧 Morning", csv.cell(D4, "Kid - Quick marks"))
        assertEquals("", csv.cell(D4, "$ANN - Quick marks"))

        val reversed = ExportCsv.parse(export(vm, linkedSetOf("child:kid", "self"), childSync()).payload.csv)
        assertEquals(listOf("Kid", ANN), reversed.people())
        assertEquals("🤧 Morning", reversed.cell(D4, "Kid - Quick marks"))
    }

    @Test
    fun `the sheet's allergen keys are the people with a record in the period and follow the synced copy`() = runTest {
        with(records) {
            entries += DiaryEntry(id = 1, date = D3, createdAt = 1)
            allergens += AllergenEntry(id = 1, diaryEntryId = 1, name = "Kask", category = AllergenCategory.OTHER, severity = 3)
        }
        val vm = loaded()
        val sheet = launch { vm.trackExportAllergens(START, END, listOf("self", "child:kid", "dependent:$DEP")) }
        advanceUntilIdle()
        assertEquals(setOf("self"), vm.refreshUiState().value.exportAllergenKeys)

        childSync().applyTo(roles)
        advanceUntilIdle()
        assertEquals(setOf("self", "child:kid"), vm.refreshUiState().value.exportAllergenKeys)
        sheet.cancel()

        val laterSheet = launch { vm.trackExportAllergens(D4, END, listOf("self", "child:kid")) }
        advanceUntilIdle()
        assertEquals(emptySet<String>(), vm.refreshUiState().value.exportAllergenKeys)
        laterSheet.cancel()
    }

    @Test
    fun `allergen records that cannot be read leave the sheet's allergen keys empty`() = runTest {
        val vm = loaded()
        coEvery { diaryEntries.getAllergensInRange(any(), any(), any()) } throws IllegalStateException("disk")

        val sheet = launch { vm.trackExportAllergens(START, END, listOf("self")) }
        advanceUntilIdle()
        assertEquals(emptySet<String>(), vm.refreshUiState().value.exportAllergenKeys)
        assertTrue(sheet.isActive)
        sheet.cancel()
    }

    private suspend fun TestScope.assertPreviewIsWritten(vm: AnalysisDataViewModel, sync: SyncState, keys: Set<String>, lang: AppLanguage, expectedScope: String) {
        sync.applyTo(roles)
        val previewed = vm.exportFileName(START, END, keys, lang)
        val written = export(vm, keys, sync, lang = lang).payload.fileName
        assertEquals("pollen-export-$expectedScope-$START-$END.csv", previewed)
        assertEquals(previewed, written)
    }

    @Test
    fun `the export sheet previews the file name the export writes for self`() = runTest {
        val profile = MutableStateFlow(UserProfile(nickname = "", avatar = "🦊"))
        every { profileStore.profileFlow } returns profile
        val vm = loaded()

        assertPreviewIsWritten(vm, syncState(), setOf("self"), AppLanguage.ET, "minu")
        assertPreviewIsWritten(vm, syncState(), setOf("self"), AppLanguage.EN, "mine")
        profile.value = UserProfile(nickname = "Ann", avatar = "🦊")
        assertPreviewIsWritten(vm, syncState(), setOf("self"), AppLanguage.EN, "ann")
    }

    @Test
    fun `the export sheet previews the file name the export writes for a child, a dependent and two people`() = runTest {
        val vm = loaded()
        val cachedOnly = syncState(names = mapOf("kid" to "Kid", DEP to "Dep"))

        assertPreviewIsWritten(vm, cachedOnly, setOf("child:kid"), AppLanguage.EN, "kid")
        assertPreviewIsWritten(vm, cachedOnly, setOf("dependent:$DEP"), AppLanguage.EN, "dep")
        assertPreviewIsWritten(vm, cachedOnly, setOf("child:uncached"), AppLanguage.EN, "child")
        assertPreviewIsWritten(vm, cachedOnly, linkedSetOf("self", "dependent:$DEP"), AppLanguage.EN, "2-people")

        roles.linkedChildren.value = listOf(LinkedChild(uid = "kid", nickname = "Mia", avatar = "🐻", colorIndex = 0))
        roles.dependents.value = listOf(DependentPerson(id = DEP, nickname = "Vanaisa", avatar = "👴", colorIndex = 0))
        assertPreviewIsWritten(vm, cachedOnly, setOf("child:kid"), AppLanguage.EN, "mia")
        assertPreviewIsWritten(vm, cachedOnly, setOf("dependent:$DEP"), AppLanguage.EN, "vanaisa")

        roles.linkedChildren.value = listOf(LinkedChild(uid = "kid", nickname = "Mõmmi", avatar = "🐻", colorIndex = 0))
        roles.dependents.value = listOf(DependentPerson(id = DEP, nickname = "Žürii", avatar = "👴", colorIndex = 0))
        assertPreviewIsWritten(vm, cachedOnly, setOf("child:kid"), AppLanguage.ET, "mommi")
        assertPreviewIsWritten(vm, cachedOnly, setOf("dependent:$DEP"), AppLanguage.ET, "zurii")
        assertPreviewIsWritten(vm, cachedOnly, setOf("child:uncached"), AppLanguage.ET, "laps")
    }

    @Test
    fun `two people with the same name are numbered in the block titles, and the preview is the written name`() = runTest {
        val vm = loaded()
        val unnamed = syncState()
        val keys = linkedSetOf("child:a", "child:b", "self")

        val event = export(vm, keys, unnamed)

        assertEquals(listOf("Child 1", "Child 2", ANN), ExportCsv.parse(event.payload.csv).people())
        assertPreviewIsWritten(vm, unnamed, keys, AppLanguage.EN, "3-people")
        assertPreviewIsWritten(vm, unnamed, setOf("child:a"), AppLanguage.EN, "child")
    }

    @Test
    fun `an unknown key exports an empty block titled with the key`() = runTest {
        val vm = loaded()
        val event = export(vm, setOf("nobody"), syncState())

        val csv = ExportCsv.parse(event.payload.csv)
        assertEquals(listOf("nobody"), csv.people())
        assertEquals("pollen-export-nobody-$START-$END.csv", event.payload.fileName)
        for (date in listOf(D1, D2, D3, D4, D5, D6, D7)) {
            assertEquals("No", csv.cell(date, "nobody - Symptom"))
            assertEquals("No", csv.cell(date, "nobody - Marked day"))
            assertEquals("", csv.cell(date, "nobody - Quick marks"))
            assertEquals("", csv.cell(date, "nobody - Location"))
        }
    }

    @Test
    fun `the csv for self, a linked child and a dependent matches the golden file byte for byte`() = runTest {
        seedOwnRecords()
        val sync = syncState(
            names = mapOf("kid" to "Kid", DEP to "Dep"),
            remoteOwnQuickMarks = listOf(QuickMark(id = 10, date = D4, icon = "😷", createdAt = 1, stationId = PARNU)),
            remoteOwnSymptomMarks = listOf(SymptomMark(id = 11, date = D6, stationId = JOHVI)),
            remoteOwnMedicationRecords = listOf(MedicationRecord(id = 60, name = "Peegelravim", createdAt = 0)),
            remoteOwnMedicationEntries = listOf(MedicationEntry(id = 61, medicationId = 60, startDate = D2, endDate = D4, createdAt = 0)),
            remoteOwnMedicationTakenLogs = listOf(MedicationTakenLog(id = 62, medicationEntryId = 61, date = D3, takenAt = 0)),
            childrenSymptomMarks = mapOf("kid" to listOf(
                SymptomMark(id = 1, date = D2, notes = "köhib, öösel", stationId = JOHVI),
                SymptomMark(id = 2, date = D6, notes = "ainult märkus", stationId = TARTU, marked = false)
            )),
            childrenDiaryDetails = mapOf("kid" to listOf(
                DiaryEntryWithDetails(
                    DiaryEntry(id = 50, date = D3, createdAt = 1, stationId = TARTU),
                    listOf(DiarySymptom(50, 1, 3)),
                    listOf(AllergenEntry(id = 1, diaryEntryId = 50, name = "Lepp", category = AllergenCategory.OTHER, severity = 2))
                )
            )),
            childrenQuickMarks = mapOf("kid" to listOf(QuickMark(id = 30, date = D4, timeSlot = TimeSlot.MORNING, icon = "🤧", createdAt = 1, stationId = PARNU))),
            childrenMedicationEntries = mapOf("kid" to listOf(MedicationEntry(id = 40, medicationId = 41, startDate = D1, endDate = D3, createdAt = 0))),
            childrenMedicationRecords = mapOf("kid" to listOf(MedicationRecord(id = 41, name = "Lapseravim", createdAt = 0))),
            childrenMedicationTakenLogs = mapOf("kid" to listOf(MedicationTakenLog(id = 1, medicationEntryId = 40, date = D2, takenAt = 0))),
            dependentSymptomMarks = mapOf(DEP to listOf(SymptomMark(id = 5, date = D5, targetUid = DEP, stationId = PARNU))),
            dependentQuickMarks = mapOf(DEP to listOf(QuickMark(id = 20, date = D6, icon = "😴", createdAt = 1, targetUid = DEP, stationId = TARTU))),
            dependentMedicationRecords = mapOf(DEP to listOf(MedicationRecord(id = 70, name = "Sõltlase peegel", targetUid = DEP, createdAt = 0))),
            dependentMedicationEntries = mapOf(DEP to listOf(MedicationEntry(id = 71, medicationId = 70, startDate = D3, endDate = D5, targetUid = DEP, createdAt = 0))),
            dependentMedicationTakenLogs = mapOf(DEP to listOf(MedicationTakenLog(id = 72, medicationEntryId = 71, date = D4, takenAt = 0)))
        )
        val vm = loaded()

        val csv = export(vm, linkedSetOf("self", "child:kid", "dependent:$DEP"), sync).payload.csv

        assertMatchesGolden("analysis_export_self_child_dependent.csv", csv)
    }

    private fun assertMatchesGolden(name: String, actual: String) {
        val outDir = repoFile("shared").toPath().resolve("build/generated_test_baselines")
        Files.createDirectories(outDir)
        val written = outDir.resolve(name)
        Files.write(written, actual.toByteArray(Charsets.UTF_8))
        val golden = javaClass.getResource("/expected_exports/$name")?.readText(Charsets.UTF_8)
            ?: error("No golden file src/commonTest/resources/expected_exports/$name; review $written and copy it there")
        assertEquals("Export changed; compare $written with src/commonTest/resources/expected_exports/$name", golden, actual)
    }

    private suspend fun TestScope.exportEvent(
        vm: AnalysisDataViewModel,
        keys: Set<String>,
        sync: SyncState,
        action: CsvExportAction = CsvExportAction.SAVE,
        lang: AppLanguage = AppLanguage.EN
    ): CsvExportEvent {
        val event = async { vm.csvExportEvent.first() }
        runCurrent()
        sync.applyTo(roles)
        vm.exportCsv(action, lang, keys)
        advanceUntilIdle()
        return withTimeout(5_000) { event.await() }
    }

    private suspend fun TestScope.export(
        vm: AnalysisDataViewModel,
        keys: Set<String>,
        sync: SyncState,
        action: CsvExportAction = CsvExportAction.SAVE,
        lang: AppLanguage = AppLanguage.EN
    ): CsvExportEvent.Ready = exportEvent(vm, keys, sync, action, lang) as CsvExportEvent.Ready

    private fun childSync() = syncState(
        names = mapOf("kid" to "Kid"),
        childrenSymptomMarks = mapOf(
            "kid" to listOf(SymptomMark(id = 1, date = D2, stationId = JOHVI), SymptomMark(id = 2, date = OUT_AFTER)),
            "other" to listOf(SymptomMark(id = 3, date = D3))
        ),
        childrenDiaryDetails = mapOf("kid" to listOf(
            DiaryEntryWithDetails(
                DiaryEntry(id = 50, date = D3, createdAt = 1, stationId = TARTU),
                listOf(DiarySymptom(50, 1, 3)),
                listOf(AllergenEntry(id = 1, diaryEntryId = 50, name = "Lepp", category = AllergenCategory.OTHER, severity = 2))
            )
        )),
        childrenQuickMarks = mapOf("kid" to listOf(
            QuickMark(id = 30, date = D4, timeSlot = TimeSlot.MORNING, icon = "🤧", createdAt = 1, stationId = PARNU)
        )),
        childrenMedicationEntries = mapOf("kid" to listOf(
            MedicationEntry(id = 40, medicationId = 41, startDate = D1, endDate = D3, createdAt = 0)
        )),
        childrenMedicationRecords = mapOf("kid" to listOf(MedicationRecord(id = 41, name = "Lapseravim", createdAt = 0))),
        childrenMedicationTakenLogs = mapOf("kid" to listOf(MedicationTakenLog(id = 1, medicationEntryId = 40, date = D2, takenAt = 0)))
    )

    private fun interface SyncState {
        fun applyTo(roles: FakeSyncRoles)
    }

    private fun syncState(
        names: Map<String, String> = emptyMap(),
        remoteOwnQuickMarks: List<QuickMark> = emptyList(),
        remoteOwnSymptomMarks: List<SymptomMark> = emptyList(),
        remoteOwnDiaryDetails: List<DiaryEntryWithDetails> = emptyList(),
        remoteOwnMedicationEntries: List<MedicationEntry> = emptyList(),
        remoteOwnMedicationRecords: List<MedicationRecord> = emptyList(),
        remoteOwnMedicationTakenLogs: List<MedicationTakenLog> = emptyList(),
        childrenSymptomMarks: Map<String, List<SymptomMark>> = emptyMap(),
        childrenDiaryDetails: Map<String, List<DiaryEntryWithDetails>> = emptyMap(),
        childrenQuickMarks: Map<String, List<QuickMark>> = emptyMap(),
        childrenMedicationEntries: Map<String, List<MedicationEntry>> = emptyMap(),
        childrenMedicationRecords: Map<String, List<MedicationRecord>> = emptyMap(),
        childrenMedicationTakenLogs: Map<String, List<MedicationTakenLog>> = emptyMap(),
        dependentSymptomMarks: Map<String, List<SymptomMark>> = emptyMap(),
        dependentDiaryDetails: Map<String, List<DiaryEntryWithDetails>> = emptyMap(),
        dependentQuickMarks: Map<String, List<QuickMark>> = emptyMap(),
        dependentMedicationEntries: Map<String, List<MedicationEntry>> = emptyMap(),
        dependentMedicationRecords: Map<String, List<MedicationRecord>> = emptyMap(),
        dependentMedicationTakenLogs: Map<String, List<MedicationTakenLog>> = emptyMap()
    ): SyncState = SyncState { r ->
        personNames.clear()
        personNames.putAll(names)
        r.remoteOwnSymptomMarks.value = remoteOwnSymptomMarks
        r.remoteOwnDiaryDetails.value = remoteOwnDiaryDetails
        r.remoteOwnMedicationEntries.value = remoteOwnMedicationEntries
        r.remoteOwnMedicationRecords.value = remoteOwnMedicationRecords
        r.remoteOwnMedicationTakenLogs.value = remoteOwnMedicationTakenLogs
        r.remoteOwnQuickMarks.value = remoteOwnQuickMarks
        r.childrenSymptomMarks.value = childrenSymptomMarks
        r.childrenDiaryDetails.value = childrenDiaryDetails
        r.childrenQuickMarks.value = childrenQuickMarks
        r.childrenMedicationEntries.value = childrenMedicationEntries
        r.childrenMedicationRecords.value = childrenMedicationRecords
        r.childrenMedicationTakenLogs.value = childrenMedicationTakenLogs
        r.dependentSymptomMarks.value = dependentSymptomMarks
        r.dependentDiaryDetails.value = dependentDiaryDetails
        r.dependentQuickMarks.value = dependentQuickMarks
        r.dependentMedicationEntries.value = dependentMedicationEntries
        r.dependentMedicationRecords.value = dependentMedicationRecords
        r.dependentMedicationTakenLogs.value = dependentMedicationTakenLogs
    }

    private companion object {
        const val START = "2026-06-01"
        const val END = "2026-06-07"
        const val D1 = "2026-06-01"
        const val D2 = "2026-06-02"
        const val D3 = "2026-06-03"
        const val D4 = "2026-06-04"
        const val D5 = "2026-06-05"
        const val D6 = "2026-06-06"
        const val D7 = "2026-06-07"
        const val OUT_AFTER = "2026-06-20"
        const val DEP = "dep1"
        const val ANN = "🦊 Ann"
        val INDICATORS = setOf(48, 49)
        val TARTU = PollenStation.TARTU.id
        val PARNU = PollenStation.PARNU.id
        val JOHVI = PollenStation.JOHVI.id
        val KURESSAARE = PollenStation.KURESSAARE.id
    }

    @Test
    fun `without a complete shared range Analuus opens on the clock's last 30 days`() {
        val clock = TestClock("2026-05-14T21:30:00Z")
        val contextRepo = selectedContextRepository(profileStore, clock).apply {
            transformContext { it.copy(dateRange = DateRange()) }
        }

        val vm = analysisDataViewModel(
            profileStore = profileStore, sync = roles, clock = clock, getMergedPollenData = realUseCase(), contextRepo = contextRepo,
        )

        assertEquals("2026-04-16", vm.dataState.value.startDate)
        assertEquals("2026-05-15", vm.dataState.value.endDate)
    }
}
