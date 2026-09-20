package ee.nano.quality

import ee.nano.data.local.DiaryDao
import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.DiaryEntryWithDetails
import ee.nano.domain.analysis.CorrelationAnalyzer
import ee.nano.domain.analysis.DatedStation
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.OieStats
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.Result
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import ee.nano.testsupport.FixedEvidenceRepository
import ee.nano.testsupport.FixedOieRepository
import ee.nano.testsupport.SEASON_END_DATE
import ee.nano.testsupport.SEASON_START_DATE
import ee.nano.testsupport.SECOND_PERSON_UID
import ee.nano.testsupport.SeasonFixture
import ee.nano.ui.diary.CalendarDay
import ee.nano.ui.diary.CalendarUiState
import ee.nano.ui.diary.CalendarViewModel
import ee.nano.ui.oie.OieUiState
import ee.nano.ui.oie.OieViewModel
import ee.nano.sync.SyncService
import ee.nano.sync.SyncViewModel
import ee.nano.util.IClock
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private object NoForecastRepository : IOieForecastRepository {
    override suspend fun getLatestForecast(locationId: String): OieForecastSnapshot? = null
}

private object FixedClock : IClock {
    override fun nowInstant(): Instant = Instant.parse("2026-08-14T00:00:00Z")
}

@OptIn(ExperimentalCoroutinesApi::class)
class StationInvarianceTest {

    private val tallinn = 23
    private val tartu = 25

    @Test(timeout = 60_000)
    fun `the analysis table and trends graph read identical merged oie`() {
        val a = mergedOie(tallinn)
        val b = mergedOie(tartu)

        assertTrue("use case produced no measurements - the assertion would be vacuous", a.isNotEmpty())
        assertEquals(a, b)
    }

    @Test(timeout = 60_000)
    fun `the diary grid is identical whichever station the records carry`() {
        val a = calendarDays(tallinn)
        val b = calendarDays(tartu)

        assertTrue("view model produced no days - the assertion would be vacuous", a.isNotEmpty())
        assertTrue(
            "fixture put no records in the rendered month - the assertion would be vacuous",
            a.any { it.hasDiaryEntry || it.quickMarkIcons.isNotEmpty() }
        )
        assertEquals(a, b)
    }

    @Test(timeout = 60_000)
    fun `measured oie statistics are identical whichever station the records carry`() {
        val a = oieStats(tallinn)
        val b = oieStats(tartu)

        assertTrue("no statistics computed - the assertion would be vacuous", a.isNotEmpty())
        assertEquals(a, b)

        val overlayA = oieRecordOverlay(SeasonFixture.createRich(tallinn), OieStation.TALLINN)
        val overlayB = oieRecordOverlay(SeasonFixture.createRich(tartu), OieStation.TARTU)
        assertTrue("no record overlay computed - the assertion would be vacuous", overlayA.isNotEmpty())
        assertEquals(overlayA, overlayB)
    }

    @Test(timeout = 60_000)
    fun `the forecast diary overlays are identical whichever station the records carry`() {
        val a = forecastOverlays(SeasonFixture.createRich(tallinn))
        val b = forecastOverlays(SeasonFixture.createRich(tartu))

        assertTrue("no overlay dates produced - the assertion would be vacuous", a.markedDates.isNotEmpty())
        assertTrue("no overlay icons produced - the assertion would be vacuous", a.iconsByDate.isNotEmpty())
        assertEquals(a, b)
    }

    @Test(timeout = 60_000)
    fun `a linked child's records stay visible whichever station they carry`() {
        val a = calendarDays(SeasonFixture.createRich(tallinn), OieStation.TALLINN, SECOND_PERSON_UID)
        val b = calendarDays(SeasonFixture.createRich(tartu), OieStation.TARTU, SECOND_PERSON_UID)

        val childRecordDays = a.count { it.recordBearing() }
        assertTrue(
            "the child had no records in the rendered month - the assertion would be vacuous",
            childRecordDays > 0
        )
        assertEquals(a, b)

        val ownerRecordDays = calendarDays(SeasonFixture.createRich(tallinn), OieStation.TALLINN)
            .count { it.recordBearing() }
        assertTrue(
            "owner and child grids did not differ - the uid scoping is not being exercised",
            ownerRecordDays != childRecordDays
        )
    }

    @Test(timeout = 60_000)
    fun `a mixed-city dataset produces the same record-bearing output as a single-city one`() {
        val mixed = SeasonFixture.createMixed()
        val single = SeasonFixture.createRich(tallinn)
        val selected = OieStation.TALLINN

        assertTrue(
            "the mixed fixture used only one station - the assertion would be vacuous",
            mixed.recordStationIds().size > 1
        )

        assertEquals(
            "Tabel/Trendid",
            mergedOie(single, selected),
            mergedOie(mixed, selected)
        )
        assertEquals("Päevik", calendarDays(single, selected), calendarDays(mixed, selected))
        assertEquals("Õietolm statistics", oieStats(single, selected), oieStats(mixed, selected))
        assertEquals(
            "Õietolm record overlay",
            oieRecordOverlay(single, selected),
            oieRecordOverlay(mixed, selected)
        )
        assertEquals("Prognoos", forecastOverlays(single), forecastOverlays(mixed))
        assertEquals(
            "a linked child's grid",
            calendarDays(single, selected, SECOND_PERSON_UID),
            calendarDays(mixed, selected, SECOND_PERSON_UID)
        )
    }

    @Test(timeout = 60_000)
    fun `overlaps now score each record against its own city`() {
        val single = SeasonFixture.createRich(tallinn)
        val mixed = SeasonFixture.createMixed()
        val oie = oiePerCity(single)

        assertTrue(
            "the mixed fixture used only one station - the assertion would be vacuous",
            mixed.recordStationIds().size > 1
        )

        val a = correlation(single, oie)
        val b = correlation(mixed, oie)

        assertTrue("fixture produced no entries", a.totalEntries > 0)
        assertTrue(
            "the single-city run found no overlaps at all - the comparison would be vacuous",
            a.markedDayCorrelations.any { it.overlapCount > 0 }
        )

        assertEquals(a.totalEntries, b.totalEntries)
        assertEquals(a.totalSymptomDays, b.totalSymptomDays)
        assertEquals(a.totalDays, b.totalDays)
        assertEquals(a.markedDayCount, b.markedDayCount)
        assertEquals(a.markedDayMedicatedCount, b.markedDayMedicatedCount)
        assertEquals(a.markedDayNonMedicatedCount, b.markedDayNonMedicatedCount)
        assertEquals(a.totalMedicationDays, b.totalMedicationDays)
        assertEquals(a.symptomFrequency, b.symptomFrequency)
        assertEquals(a.allergenFrequency, b.allergenFrequency)
        assertEquals(a.timeOfDayPattern, b.timeOfDayPattern)

        val overlapsA = a.markedDayCorrelations.associate { it.indicatorId to it.overlapCount }
        val overlapsB = b.markedDayCorrelations.associate { it.indicatorId to it.overlapCount }
        assertTrue(
            "the overlaps did not move when the records changed city - per-record matching is not " +
                "reaching the result (single=$overlapsA mixed=$overlapsB)",
            overlapsA != overlapsB
        )
    }

    @Test(timeout = 60_000)
    fun `a record whose city was not retrieved is not scored against another city`() {
        val mixed = SeasonFixture.createMixed()
        val tallinnOnly = mapOf(OieStation.TALLINN to mixed.oie.map { it.copy() })
        val everyCityGetsTallinnsAir = OieStation.entries.associateWith { mixed.oie.map { r -> r.copy() } }

        val withheld = correlation(mixed, tallinnOnly)
        val substituted = correlation(mixed, everyCityGetsTallinnsAir)

        assertTrue(
            "the substituted run found no overlaps - the comparison would be vacuous",
            substituted.markedDayCorrelations.any { it.overlapCount > 0 }
        )
        assertTrue(
            "records from a city that was never retrieved were scored anyway",
            withheld.markedDayCorrelations.sumOf { it.overlapCount } <
                substituted.markedDayCorrelations.sumOf { it.overlapCount }
        )
        assertEquals(substituted.totalEntries, withheld.totalEntries)
        assertEquals(substituted.markedDayCount, withheld.markedDayCount)
    }

    @Test(timeout = 60_000)
    fun `the medication cohort comparison is currently identical whichever station the records carry`() {
        val a = effectiveness(tallinn)
        val b = effectiveness(tartu)

        val cohorts = a.oieComparisons.flatMap {
            listOf(it.evidence.medicationStats.denominator, it.evidence.nonMedicationStats.denominator)
        }
        assertTrue("fixture did not populate both medication cohorts", cohorts.any { it > 0 })

        assertEquals(a.timeline.size, b.timeline.size)
        a.timeline.zip(b.timeline).forEach { (x, y) ->
            assertEquals(x.date, y.date)
            assertEquals(x.dominantOie, y.dominantOie)
            assertEquals(x.oieSeverity, y.oieSeverity)
            assertEquals(x.hasSymptoms, y.hasSymptoms)
            assertEquals(x.hasMarkedDay, y.hasMarkedDay)
            assertEquals(x.takenMedication, y.takenMedication)
            assertEquals(x.isMedicationCourseActive, y.isMedicationCourseActive)
            assertEquals(x.symptoms, y.symptoms)
            assertEquals(x.oieMeasurements, y.oieMeasurements)
        }

        assertEquals(a.oieComparisons.size, b.oieComparisons.size)
        a.oieComparisons.zip(b.oieComparisons).forEach { (x, y) ->
            assertEquals(x.indicator, y.indicator)
            assertEquals(x.evidence.medicationStats, y.evidence.medicationStats)
            assertEquals(x.evidence.nonMedicationStats, y.evidence.nonMedicationStats)
        }
    }

    private fun mergedOie(stationId: Int) =
        mergedOie(SeasonFixture.createRich(stationId), OieStation.fromIdOrDefault(stationId))

    private fun mergedOie(fixture: SeasonFixture, selected: OieStation) = runBlocking {
        val useCase = GetMergedOieDataUseCase(
            oieRepo = FixedOieRepository(fixture),
            forecastRepo = NoForecastRepository,
            clock = FixedClock
        )
        useCase(
            indicatorIds = OieIndicator.entries.map { it.id }.toSet(),
            startIso = SEASON_START_DATE,
            endIso = SEASON_END_DATE,
            station = selected
        )
    }

    private fun oieStats(stationId: Int): Map<Int, OieStats> =
        oieStats(SeasonFixture.createRich(stationId), OieStation.fromIdOrDefault(stationId))

    private fun oieStats(fixture: SeasonFixture, selected: OieStation): Map<Int, OieStats> =
        oieState(fixture, selected).first

    private fun oieRecordOverlay(
        fixture: SeasonFixture,
        selected: OieStation
    ): Map<String, List<String>> = oieState(fixture, selected).second

    private fun oieState(
        fixture: SeasonFixture,
        selected: OieStation
    ): Pair<Map<Int, OieStats>, Map<String, List<String>>> {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
        val dao = mockk<DiaryDao>()
        coEvery { dao.getAllSymptomsOnce() } returns fixture.evidence.symptomRecords
        coEvery { dao.getAllMedicationsOnce(any()) } returns fixture.evidence.medicationRecords
        coEvery { dao.getMarkedDatesInRange(any(), any(), any()) } returns
            fixture.evidence.symptomMarks.map { it.date }
        coEvery { dao.getDiarySymptomsInRange(any(), any(), any()) } returns fixture.evidence.diarySymptoms
        coEvery { dao.getEntriesInRange(any(), any(), any()) } returns fixture.evidence.diaryEntries
        coEvery { dao.getMedicationEntriesInRange(any(), any(), any()) } returns fixture.evidence.medicationEntries

        val profileStore = mockk<IUserProfileRepository>(relaxed = true)
        every { profileStore.getSelectedStation() } returns selected
        every { profileStore.showSymptomsFlow } returns MutableStateFlow(true)

        val viewModel = OieViewModel(FixedOieRepository(fixture), dao, profileStore)
        viewModel.fetchOieData()
        dispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("oie state never became Success: $state", state is OieUiState.Success)
        return (state as OieUiState.Success).stats to viewModel.symptomsByDate.value
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun calendarDays(stationId: Int): List<CalendarDay> =
        calendarDays(SeasonFixture.createRich(stationId), OieStation.fromIdOrDefault(stationId))

    private fun calendarDays(
        fixture: SeasonFixture,
        selected: OieStation,
        targetUid: String? = null
    ): List<CalendarDay> {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            val dao = mockk<DiaryDao>()
            every { dao.getAllSymptoms() } returns flowOf(fixture.evidence.symptomRecords)
            every { dao.getAllCustomIcons() } returns flowOf(emptyList())
            every { dao.getAllMedications(any()) } returns flowOf(fixture.evidence.medicationRecords)
            coEvery { dao.getMedicationTakenLogsForDate(any(), any()) } returns emptyList()
            coEvery { dao.syncMedicationStatuses(any()) } returns emptyList()
            coEvery { dao.getDatesWithEntries(any(), isNull()) } returns
                fixture.evidence.diaryEntries.filter { it.targetUid == null }.map { it.date }
            coEvery { dao.getDatesWithEntries(any(), not(isNull<String>())) } answers {
                val uid = secondArg<String?>()
                fixture.evidence.diaryEntries.filter { it.targetUid == uid }.map { it.date }
            }
            coEvery { dao.getQuickMarksForMonth(any(), isNull()) } returns
                fixture.quickMarks.filter { it.targetUid == null }
            coEvery { dao.getQuickMarksForMonth(any(), not(isNull<String>())) } answers {
                val uid = secondArg<String?>()
                fixture.quickMarks.filter { it.targetUid == uid }
            }
            coEvery { dao.getSymptomMarksInRange(any(), any(), isNull()) } returns
                fixture.evidence.symptomMarks.filter { it.targetUid == null }
            coEvery { dao.getSymptomMarksInRange(any(), any(), not(isNull<String>())) } answers {
                val uid = thirdArg<String?>()
                fixture.evidence.symptomMarks.filter { it.targetUid == uid }
            }
            coEvery { dao.getEntriesInRange(any(), any(), any()) } returns fixture.evidence.diaryEntries
            coEvery { dao.getAllSymptomsOnce() } returns fixture.evidence.symptomRecords
            coEvery { dao.getDiarySymptomsInRange(any(), any(), any()) } returns fixture.evidence.diarySymptoms
            coEvery { dao.getMedicationEntriesForMonthOwn(any(), any()) } returns fixture.evidence.medicationEntries
            coEvery { dao.getAllMedicationsOnce(any()) } returns fixture.evidence.medicationRecords
            coEvery { dao.getActiveMedicationEntriesOwn() } returns fixture.evidence.medicationEntries
            coEvery { dao.getAllMedicationEntriesOwn() } returns fixture.evidence.medicationEntries

            val profileStore = mockk<IUserProfileRepository>(relaxed = true)
            every { profileStore.getSelectedStation() } returns selected

            val viewModel = CalendarViewModel(
                dao = dao,
                oieRepo = mockk(relaxed = true),
                application = mockk(relaxed = true),
                todayProvider = { "2026-06-15" },
                profileStore = profileStore
            )
            if (targetUid != null) viewModel.setActiveTargetUid(targetUid)
            viewModel.navigateToMonth(2026, 6)
            repeat(10) { dispatcher.scheduler.runCurrent() }

            val state = viewModel.calendarState.value
            assertTrue("calendar never became Ready: $state", state is CalendarUiState.Ready)
            return (state as CalendarUiState.Ready).days
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun CalendarDay.recordBearing(): Boolean =
        hasDiaryEntry || quickMarkIcons.isNotEmpty() || symptomIcons.isNotEmpty()

    private data class ForecastOverlays(
        val markedDates: Set<String>,
        val iconsByDate: Map<String, List<String>>,
        val symptomsByDate: Map<String, List<String>>,
        val medicationPeriods: List<MedicationPeriodDisplay>
    )

    private fun forecastOverlays(
        fixture: SeasonFixture,
        activePerson: PersonTarget = PersonTarget.Self
    ): ForecastOverlays {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            val dao = mockk<DiaryDao>()
            every { dao.getAllSymptoms() } returns flowOf(fixture.evidence.symptomRecords)
            coEvery { dao.getMarkedDatesInRange(any(), any(), any()) } returns
                fixture.evidence.symptomMarks.filter { it.targetUid == null }.map { it.date }
            coEvery { dao.getEntriesInRange(any(), any(), any()) } returns fixture.evidence.diaryEntries
            coEvery { dao.getAllSymptomsOnce() } returns fixture.evidence.symptomRecords
            coEvery { dao.getDiarySymptomsInRange(any(), any(), any()) } returns fixture.evidence.diarySymptoms
            coEvery { dao.getQuickMarksInRange(any(), any(), any()) } returns fixture.quickMarks
            coEvery { dao.getMedicationEntriesInRange(any(), any(), any()) } returns
                fixture.evidence.medicationEntries
            coEvery { dao.getAllMedicationsOnce(any()) } returns fixture.evidence.medicationRecords

            val profileStore = mockk<UserProfileStore>(relaxed = true)
            every { profileStore.get() } returns ee.nano.domain.model.UserProfile()

            val contextRepo = mockk<ISelectedContextRepository>(relaxed = true)
            every { contextRepo.selectedContext } returns
                MutableStateFlow(SelectedAppContext(activePerson = activePerson))

            val syncService = mockk<SyncService>(relaxed = true)
            every { syncService.isAvailable } returns MutableStateFlow(true)
            every { syncService.isGuestSession } returns MutableStateFlow(false)
            every { syncService.hasLinkedParents } returns MutableStateFlow(false)
            every { syncService.remoteProfile } returns MutableStateFlow(null)
            every { syncService.currentUid } returns MutableStateFlow<String?>("owner")
            every { syncService.linkedChildren } returns MutableStateFlow(emptyList())
            every { syncService.linkedParentsList } returns MutableStateFlow(emptyList())
            every { syncService.dependents } returns MutableStateFlow(emptyList())
            every { syncService.lastError } returns MutableStateFlow(null)
            every { syncService.childrenQuickMarks } returns MutableStateFlow(emptyMap())
            every { syncService.childrenDiaryEntries } returns MutableStateFlow(emptyMap())
            every { syncService.childrenDiaryDetails } returns
                MutableStateFlow<Map<String, List<DiaryEntryWithDetails>>>(emptyMap())
            every { syncService.childrenSymptomMarks } returns MutableStateFlow(emptyMap())
            every { syncService.childrenMedicationEntries } returns MutableStateFlow(emptyMap())
            every { syncService.childrenMedicationRecords } returns MutableStateFlow(emptyMap())
            every { syncService.childrenMedicationTakenLogs } returns MutableStateFlow(emptyMap())
            every { syncService.dependentSymptomMarks } returns MutableStateFlow(emptyMap())
            every { syncService.dependentQuickMarks } returns MutableStateFlow(emptyMap())
            every { syncService.dependentDiaryDetails } returns MutableStateFlow(emptyMap())
            every { syncService.dependentMedicationEntries } returns MutableStateFlow(emptyMap())
            every { syncService.dependentMedicationRecords } returns MutableStateFlow(emptyMap())
            every { syncService.dependentMedicationTakenLogs } returns MutableStateFlow(emptyMap())
            every { syncService.remoteOwnSymptomMarks } returns MutableStateFlow(emptyList())
            every { syncService.remoteOwnQuickMarks } returns MutableStateFlow(emptyList())
            every { syncService.remoteOwnDiaryEntries } returns MutableStateFlow(emptyList())
            every { syncService.remoteOwnDiaryDetails } returns MutableStateFlow(emptyList())
            every { syncService.remoteOwnMedicationEntries } returns MutableStateFlow(emptyList())
            every { syncService.remoteOwnMedicationRecords } returns MutableStateFlow(emptyList())
            every { syncService.remoteOwnMedicationTakenLogs } returns MutableStateFlow(emptyList())
            every { syncService.roleChangeRequests } returns MutableStateFlow(emptyList())
            every { syncService.roleChangePending } returns MutableStateFlow(false)
            every { syncService.accountDeletionRequests } returns MutableStateFlow(emptyList())
            every { syncService.systemMessages } returns MutableStateFlow(emptyList())

            val viewModel = SyncViewModel(profileStore, dao, contextRepo, syncService)
            viewModel.loadForecastMarkOverlays(SEASON_START_DATE, SEASON_END_DATE)
            dispatcher.scheduler.advanceUntilIdle()

            return ForecastOverlays(
                markedDates = viewModel.forecastTrendMarkedDates.value,
                iconsByDate = viewModel.forecastMarkIconsByDate.value,
                symptomsByDate = viewModel.forecastSymptomsByDate.value,
                medicationPeriods = viewModel.forecastMedicationPeriods.value
            )
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun correlation(stationId: Int) = correlation(SeasonFixture.createRich(stationId))

    private fun oiePerCity(fixture: SeasonFixture): Map<OieStation, List<OieMeasurement>> =
        OieStation.entries.associateWith { station ->
            if (station == OieStation.TALLINN) fixture.oie.map { it.copy() }
            else fixture.oie.map { row ->
                row.copy(value = ((row.value.toFloatOrNull() ?: 0f) / 100f).toString())
            }
        }

    private fun correlation(fixture: SeasonFixture) = correlation(fixture, oiePerCity(fixture))

    private fun correlation(
        fixture: SeasonFixture,
        oieByStation: Map<OieStation, List<OieMeasurement>>
    ) = fixture.let { f ->
            CorrelationAnalyzer.analyze(
                entries = f.evidence.diaryEntries,
                symptomMarks = f.evidence.symptomMarks.map {
                    DatedStation(it.date, OieStation.fromIdOrDefault(it.stationId))
                },
                allDiarySymptoms = f.evidence.diarySymptoms,
                symptoms = f.evidence.symptomRecords,
                allergens = f.allergens,
                oieByStation = oieByStation,
                medicationPeriods = f.medicationPeriods,
                startIso = SEASON_START_DATE,
                endIso = SEASON_END_DATE
            )
        }

    private fun effectiveness(stationId: Int) = effectiveness(SeasonFixture.createRich(stationId))

    private fun effectiveness(fixture: SeasonFixture) = runBlocking {
        val useCase = GetEffectivenessTimelineUseCase(
            oieRepository = FixedOieRepository(fixture),
            evidenceRepository = FixedEvidenceRepository(fixture)
        )
        val result = useCase(SEASON_START_DATE, SEASON_END_DATE, PersonTarget.Self)
        assertTrue("effectiveness use case failed: $result", result is Result.Success)
        (result as Result.Success).data
    }
}
