package ee.nano.quality

import ee.nano.testsupport.NoForecastRepository
import ee.nano.testsupport.unstubAndroidLog
import ee.nano.testsupport.stubAndroidLog
import org.junit.After
import org.junit.Before
import ee.nano.testsupport.TestClock
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.analysis.CorrelationAnalyzer
import ee.nano.domain.analysis.DatedStation
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.OieStats
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.Result
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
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
import ee.nano.ui.diary.resolveActiveRemoteRecords
import ee.nano.ui.analysis.AnalysisDataViewModel
import ee.nano.ui.oie.OieUiState
import ee.nano.ui.oie.OieViewModel
import ee.nano.sync.SyncService
import ee.nano.sync.SyncViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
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
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.calendarViewModel
import ee.nano.testsupport.oieViewModel
import ee.nano.testsupport.analysisDataViewModel
import ee.nano.testsupport.syncViewModel


private val fixedClock get() = TestClock("2026-08-14T00:00:00Z")

@OptIn(ExperimentalCoroutinesApi::class)
class StationInvarianceTest {

    @Before
    fun stubLog() = stubAndroidLog()

    @After
    fun unstubLog() = unstubAndroidLog()

    private val tallinn = 23
    private val tartu = 25

    private val everyStation = OieStation.entries

    @Test(timeout = 60_000)
    fun `the analysis table and trends graph read identical merged pollen`() {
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
    fun `measured pollen statistics are identical whichever station the records carry`() {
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

    @Test(timeout = 180_000)
    fun `a linked child's records stay visible whichever station they carry`() {
        val june = "2026-06"
        for (fixture in listOf(SeasonFixture.createRich(tallinn), SeasonFixture.createRich(tartu), SeasonFixture.createMixed())) {
            val childMarks = fixture.evidence.symptomMarks.filter { it.targetUid == SECOND_PERSON_UID }
            val childQuick = fixture.quickMarks.filter { it.targetUid == SECOND_PERSON_UID }
            val juneMarkIds = childMarks.filter { it.date.startsWith(june) }.map { it.id }.toSet()
            val juneQuickIcons = childQuick.filter { it.date.startsWith(june) }.groupBy({ it.date }, { it.icon })
            assertTrue("the child has no day marks in June - the assertion would be vacuous", juneMarkIds.isNotEmpty())
            assertTrue("the child has no quick marks in June - the assertion would be vacuous", juneQuickIcons.isNotEmpty())

            for (selected in everyStation) {
                val at = "with $selected selected"

                val diary = diaryView(fixture, selected, SECOND_PERSON_UID)
                assertEquals("Päevik lost a child's day mark $at", juneMarkIds, diary.dayMarkIds)
                assertEquals("Päevik lost a child's quick mark $at", juneQuickIcons, diary.quickMarkIconsByDate)
                assertTrue("the owner's diary entries leaked into the child's grid $at", diary.days.none { it.hasDiaryEntry })

                val forecast = forecastOverlays(fixture, selected, PersonTarget.LinkedChild(SECOND_PERSON_UID))
                assertEquals("Prognoos lost a child's day mark $at", childMarks.map { it.date }.toSet(), forecast.markedDates)
                assertEquals("Prognoos lost a child's quick mark $at", childQuick.groupBy({ it.date }, { it.icon }), forecast.iconsByDate)

                val oie = oieState(fixture, selected, externalMarks = childMarks, wholeSeason = true).second
                assertTrue(
                    "Õietolm lost a child's day mark $at: missing ${childMarks.map { it.date }.toSet() - oie.markedDates}",
                    oie.markedDates.containsAll(childMarks.map { it.date })
                )

                val analysis = analysisRecords(fixture, selected, childMarks = childMarks)
                assertEquals("Analüüs lost a child's day mark $at", childMarks.map { it.date }.toSet(), analysis.markedDates)
            }
        }
    }

    @Test(timeout = 180_000)
    fun `Päevik's synced records of a linked child all reach the grid whichever station they carry`() {
        for (fixture in listOf(SeasonFixture.createRich(tallinn), SeasonFixture.createRich(tartu), SeasonFixture.createMixed())) {
            val childMarks = fixture.evidence.symptomMarks.filter { it.targetUid == SECOND_PERSON_UID }
            val childQuick = fixture.quickMarks.filter { it.targetUid == SECOND_PERSON_UID }
            val symptomsByEntry = fixture.evidence.diarySymptoms.groupBy { it.diaryEntryId }
            val childDetails = fixture.evidence.diaryEntries.map { entry ->
                DiaryEntryWithDetails(
                    entry = entry.copy(targetUid = null),
                    symptoms = symptomsByEntry[entry.id].orEmpty(),
                    allergens = fixture.allergens.filter { it.diaryEntryId == entry.id },
                    symptomRecords = fixture.evidence.symptomRecords.map { it.copy(icon = "🤧") }
                )
            }
            assertTrue("the child has no synced records - the assertion would be vacuous", childMarks.isNotEmpty() && childQuick.isNotEmpty() && childDetails.isNotEmpty())
            assertTrue("no synced symptoms - the icon assertion would be vacuous", childDetails.any { it.symptoms.isNotEmpty() })

            val records = resolveActiveRemoteRecords(
                selectedChildUid = SECOND_PERSON_UID,
                selectedDependentId = null,
                useRemoteOwnData = true,
                childrenSymptomMarks = mapOf(SECOND_PERSON_UID to childMarks),
                dependentSymptomMarks = mapOf("dependent" to listOf(SymptomMark(id = 999, date = SEASON_START_DATE))),
                childrenDiaryDetails = mapOf(SECOND_PERSON_UID to childDetails),
                dependentDiaryDetails = emptyMap(),
                childrenQuickMarks = mapOf(SECOND_PERSON_UID to childQuick),
                dependentQuickMarks = emptyMap(),
                ownDiaryDetails = listOf(DiaryEntryWithDetails(DiaryEntry(id = 998, date = SEASON_END_DATE), emptyList(), emptyList())),
                ownQuickMarks = emptyList(),
                allSymptoms = emptyList(),
                localQuickMarkIds = emptySet()
            )

            assertEquals(childMarks.map { it.id }.toSet(), records.symptomMarks.map { it.id }.toSet())
            assertEquals(childDetails.map { it.entry.date }.toSet(), records.diaryDates)
            assertEquals(childQuick.groupBy({ it.date }, { it.icon }), records.quickMarksByDate)
            assertEquals(
                "a synced symptom's icon comes from its own record",
                childDetails.filter { it.symptoms.isNotEmpty() }.map { it.entry.date }.toSet(),
                records.symptomIconsByDate.keys
            )
        }
    }

    @Test(timeout = 180_000)
    fun `the analysis table's records are identical whichever station they carry or is selected`() {
        val baseline = analysisRecords(SeasonFixture.createRich(tallinn), OieStation.DEFAULT)
        assertTrue("no marked dates - the assertion would be vacuous", baseline.markedDates.isNotEmpty())
        assertTrue("no severities - the assertion would be vacuous", baseline.severityByDate.isNotEmpty())
        assertTrue("no symptom ids - the assertion would be vacuous", baseline.symptomIdsByDate.isNotEmpty())
        assertTrue("no medication periods - the assertion would be vacuous", baseline.medicationPeriods.isNotEmpty())

        for (selected in everyStation) {
            for ((name, fixture) in listOf(
                "all at Tallinn" to SeasonFixture.createRich(tallinn),
                "all at Tartu" to SeasonFixture.createRich(tartu),
                "mixed cities" to SeasonFixture.createMixed()
            )) {
                assertEquals("Analüüs records moved: $name, $selected selected", baseline, analysisRecords(fixture, selected))
            }
        }
    }

    @Test(timeout = 180_000)
    fun `a mixed-city dataset produces the same record-bearing output as a single-city one`() {
        val mixed = SeasonFixture.createMixed()
        val single = SeasonFixture.createRich(tallinn)

        mixed.stationIdsByKind("2026-06").forEach { (kind, stations) ->
            assertTrue("the mixed fixture's $kind in June use only $stations - the assertion would be vacuous", stations.size > 1)
        }

        val reference = mapOf(
            "Päevik" to diaryView(single, OieStation.DEFAULT),
            "Päevik, linked child" to diaryView(single, OieStation.DEFAULT, SECOND_PERSON_UID),
            "Õietolm records" to oieRecordOverlay(single, OieStation.DEFAULT),
            "Prognoos" to forecastOverlays(single),
            "Prognoos, linked child" to forecastOverlays(single, OieStation.DEFAULT, PersonTarget.LinkedChild(SECOND_PERSON_UID))
        )
        assertTrue("Päevik: no records rendered", (reference.getValue("Päevik") as DiaryView).dayMarkIds.isNotEmpty())
        assertTrue("Päevik, child: no records rendered", (reference.getValue("Päevik, linked child") as DiaryView).dayMarkIds.isNotEmpty())
        assertTrue("Õietolm: no records drawn", (reference.getValue("Õietolm records") as OieOverlay).isNotEmpty())
        assertTrue("Prognoos: no records drawn", (reference.getValue("Prognoos") as ForecastOverlays).markedDates.isNotEmpty())
        assertTrue("Prognoos, child: no records drawn", (reference.getValue("Prognoos, linked child") as ForecastOverlays).markedDates.isNotEmpty())

        for (selected in everyStation) {
            for (fixture in listOf(single, mixed)) {
                val which = if (fixture === mixed) "mixed" else "single-city"
                val actual = mapOf(
                    "Päevik" to diaryView(fixture, selected),
                    "Päevik, linked child" to diaryView(fixture, selected, SECOND_PERSON_UID),
                    "Õietolm records" to oieRecordOverlay(fixture, selected),
                    "Prognoos" to forecastOverlays(fixture, selected),
                    "Prognoos, linked child" to forecastOverlays(fixture, selected, PersonTarget.LinkedChild(SECOND_PERSON_UID))
                )
                reference.forEach { (surface, expected) ->
                    assertEquals("$surface moved: $which fixture, $selected selected", expected, actual.getValue(surface))
                }
            }
        }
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
    fun `the medication cohort comparison is identical whichever station the records carry when every city has the same air`() {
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

    @Test(timeout = 60_000)
    fun `the medication comparison and timeline now score each record against its own city`() {
        val single = SeasonFixture.createRich(tallinn)
        val mixed = SeasonFixture.createMixed()
        val oie = oiePerCity(single)
        assertTrue("the mixed fixture used only one station", mixed.recordStationIds().size > 1)

        val a = effectiveness(single, oie)
        val b = effectiveness(mixed, oie)

        assertEquals(a.timeline.map { it.date }, b.timeline.map { it.date })
        assertEquals(a.timeline.map { it.hasMarkedDay }, b.timeline.map { it.hasMarkedDay })
        assertTrue(
            "the timeline's pollen did not move when the records changed city",
            a.timeline.map { it.oieMeasurements } != b.timeline.map { it.oieMeasurements }
        )
        assertTrue(b.unavailableStations.isEmpty())
    }

    private fun effectiveness(
        fixture: SeasonFixture,
        oieByStation: Map<OieStation, List<OieMeasurement>>
    ) = runBlocking {
        val repo = object : IOieRepository {
            override suspend fun getOieData(range: String, station: OieStation) =
                oieByStation.getValue(station).map { it.copy() }
            override suspend fun getOieDataCustom(indicators: String, range: String, station: OieStation) =
                getOieData(range, station)
            override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation) =
                getOieData("", station)
        }
        val result = GetEffectivenessTimelineUseCase(repo, FixedEvidenceRepository(fixture))(
            SEASON_START_DATE, SEASON_END_DATE, PersonTarget.Self, OieStation.TALLINN
        )
        assertTrue("effectiveness use case failed: $result", result is Result.Success)
        (result as Result.Success).data
    }

    private fun mergedOie(stationId: Int) =
        mergedOie(SeasonFixture.createRich(stationId), OieStation.fromIdOrDefault(stationId))

    private fun mergedOie(fixture: SeasonFixture, selected: OieStation) = runBlocking {
        val useCase = GetMergedOieDataUseCase(
            oieRepo = FixedOieRepository(fixture),
            forecastRepo = NoForecastRepository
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
    ): OieOverlay = oieState(fixture, selected).second

    private data class OieOverlay(
        val markedDates: Set<String>,
        val symptomsByDate: Map<String, List<String>>
    ) {
        fun isNotEmpty() = markedDates.isNotEmpty() || symptomsByDate.isNotEmpty()
    }

    private fun oieState(
        fixture: SeasonFixture,
        selected: OieStation,
        externalMarks: List<SymptomMark> = emptyList(),
        wholeSeason: Boolean = false
    ): Pair<Map<Int, OieStats>, OieOverlay> {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
        val diaryEntries = mockk<IDiaryEntryRepository>()
        val medications = mockk<IMedicationRepository>()
        val symptomCatalog = mockk<ISymptomCatalogRepository>()
        val dayMarks = mockk<IDayMarkRepository>()
        coEvery { symptomCatalog.getAllSymptomsOnce() } returns fixture.evidence.symptomRecords
        coEvery { medications.getAllMedicationsOnce(any()) } returns fixture.evidence.medicationRecords
        coEvery { dayMarks.getMarkedDatesInRange(any(), any(), any()) } returns
            fixture.evidence.symptomMarks.filter { it.targetUid == null }.map { it.date }
        coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), any()) } returns fixture.evidence.diarySymptoms
        coEvery { diaryEntries.getEntriesInRange(any(), any(), any()) } returns fixture.evidence.diaryEntries
        coEvery { medications.getMedicationEntriesInRange(any(), any(), any()) } returns fixture.evidence.medicationEntries

        val profileStore = mockk<IUserProfileRepository>(relaxed = true)
        every { profileStore.getSelectedStation() } returns selected
        every { profileStore.showSymptomsFlow } returns MutableStateFlow(true)

        val viewModel = oieViewModel(repository = FixedOieRepository(fixture), diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications, profileStore = profileStore)
        if (wholeSeason) viewModel.setCustomDateRange(SEASON_START_DATE, SEASON_END_DATE)
        viewModel.setExternalSymptomData(externalMarks)
        viewModel.fetchOieData()
        dispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("pollen state never became Success: $state", state is OieUiState.Success)
        return (state as OieUiState.Success).stats to
            OieOverlay(viewModel.symptomMarkedDates.value, viewModel.symptomsByDate.value)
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
    ): List<CalendarDay> = diaryView(fixture, selected, targetUid).days

    private data class DiaryView(
        val days: List<CalendarDay>,
        val dayMarkIds: Set<Long>,
        val quickMarkIconsByDate: Map<String, List<String>>
    )

    private fun diaryView(
        fixture: SeasonFixture,
        selected: OieStation,
        targetUid: String? = null
    ): DiaryView {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            val medications = mockk<IMedicationRepository>()
            val diaryEntries = mockk<IDiaryEntryRepository>()
            val symptomCatalog = mockk<ISymptomCatalogRepository>()
            val dayMarks = mockk<IDayMarkRepository>()
            every { symptomCatalog.getAllSymptoms() } returns flowOf(fixture.evidence.symptomRecords)
            every { symptomCatalog.getAllCustomIcons() } returns flowOf(emptyList())
            every { medications.getAllMedications(any()) } returns flowOf(fixture.evidence.medicationRecords)
            coEvery { medications.getMedicationTakenLogsForDate(any(), any()) } returns emptyList()
            coEvery { medications.syncMedicationStatuses(any()) } returns emptyList()
            coEvery { diaryEntries.getDatesWithEntries(any(), isNull()) } returns
                fixture.evidence.diaryEntries.filter { it.targetUid == null }.map { it.date }
            coEvery { diaryEntries.getDatesWithEntries(any(), not(isNull<String>())) } answers {
                val uid = secondArg<String?>()
                fixture.evidence.diaryEntries.filter { it.targetUid == uid }.map { it.date }
            }
            coEvery { dayMarks.getQuickMarksForMonth(any(), isNull()) } returns
                fixture.quickMarks.filter { it.targetUid == null }
            coEvery { dayMarks.getQuickMarksForMonth(any(), not(isNull<String>())) } answers {
                val uid = secondArg<String?>()
                fixture.quickMarks.filter { it.targetUid == uid }
            }
            coEvery { dayMarks.getSymptomMarksInRange(any(), any(), any()) } answers {
                val (start, end, uid) = Triple(firstArg<String>(), secondArg<String>(), thirdArg<String?>())
                fixture.evidence.symptomMarks.filter { it.targetUid == uid && it.date in start..end }
            }
            coEvery { diaryEntries.getEntriesInRange(any(), any(), any()) } answers {
                val (start, end, uid) = Triple(firstArg<String>(), secondArg<String>(), thirdArg<String?>())
                fixture.evidence.diaryEntries.filter { it.targetUid == uid && it.date in start..end }
            }
            coEvery { symptomCatalog.getAllSymptomsOnce() } returns fixture.evidence.symptomRecords
            coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), any()) } answers {
                val uid = thirdArg<String?>()
                val entryIds = fixture.evidence.diaryEntries.filter { it.targetUid == uid }.map { it.id }.toSet()
                fixture.evidence.diarySymptoms.filter { it.diaryEntryId in entryIds }
            }
            coEvery { medications.getMedicationEntriesForMonthOwn(any(), any()) } returns fixture.evidence.medicationEntries
            coEvery { medications.getAllMedicationsOnce(any()) } returns fixture.evidence.medicationRecords
            coEvery { medications.getActiveMedicationEntriesOwn() } returns fixture.evidence.medicationEntries
            coEvery { medications.getAllMedicationEntriesOwn() } returns fixture.evidence.medicationEntries

            val profileStore = mockk<IUserProfileRepository>(relaxed = true)
            every { profileStore.getSelectedStation() } returns selected

            val viewModel = calendarViewModel(
                medications = medications,
                diaryEntries = diaryEntries,
                symptomCatalog = symptomCatalog,
                dayMarks = dayMarks,
                oieRepo = mockk(relaxed = true),
                reminderScheduler = FakeMedicationReminderScheduler(),
                todayProvider = { "2026-06-15" },
                profileStore = profileStore
            )
            if (targetUid != null) viewModel.setActiveTargetUid(targetUid)
            viewModel.navigateToMonth(2026, 6)
            repeat(10) { dispatcher.scheduler.runCurrent() }

            val state = viewModel.calendarState.value
            assertTrue("calendar never became Ready: $state", state is CalendarUiState.Ready)
            val days = (state as CalendarUiState.Ready).days
            return DiaryView(
                days = days,
                dayMarkIds = viewModel.localSymptomMarks.value.map { it.id }.toSet(),
                quickMarkIconsByDate = days.filter { it.quickMarkIcons.isNotEmpty() }
                    .associate { it.dateStr to it.quickMarkIcons }
            )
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
        selected: OieStation = OieStation.DEFAULT,
        activePerson: PersonTarget = PersonTarget.Self
    ): ForecastOverlays {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            val medications = mockk<IMedicationRepository>()
            val diaryEntries = mockk<IDiaryEntryRepository>()
            val symptomCatalog = mockk<ISymptomCatalogRepository>()
            val dayMarks = mockk<IDayMarkRepository>()
            every { symptomCatalog.getAllSymptoms() } returns flowOf(fixture.evidence.symptomRecords)
            coEvery { dayMarks.getMarkedDatesInRange(any(), any(), any()) } returns
                fixture.evidence.symptomMarks.filter { it.targetUid == null }.map { it.date }
            coEvery { diaryEntries.getEntriesInRange(any(), any(), any()) } returns fixture.evidence.diaryEntries
            coEvery { symptomCatalog.getAllSymptomsOnce() } returns fixture.evidence.symptomRecords
            coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), any()) } returns fixture.evidence.diarySymptoms
            coEvery { dayMarks.getQuickMarksInRange(any(), any(), any()) } answers {
                fixture.quickMarks.filter { it.targetUid == thirdArg<String?>() }
            }
            coEvery { medications.getMedicationEntriesInRange(any(), any(), any()) } returns
                fixture.evidence.medicationEntries
            coEvery { medications.getAllMedicationsOnce(any()) } returns fixture.evidence.medicationRecords

            val profileStore = mockk<UserProfileStore>(relaxed = true)
            every { profileStore.get() } returns ee.nano.domain.model.UserProfile()
            every { profileStore.profileFlow } returns MutableStateFlow(ee.nano.domain.model.UserProfile())

            val contextRepo = mockk<ISelectedContextRepository>(relaxed = true)
            every { contextRepo.selectedContext } returns
                MutableStateFlow(SelectedAppContext(activePerson = activePerson, station = selected))

            val syncService = mockk<SyncService>(relaxed = true)
            every { syncService.isAvailable } returns MutableStateFlow(true)
            every { syncService.hasLinkedParents } returns MutableStateFlow(false)
            every { syncService.currentUid } returns MutableStateFlow<String?>("owner")
            every { syncService.linkedChildren } returns MutableStateFlow(emptyList())
            every { syncService.linkedParentsList } returns MutableStateFlow(emptyList())
            every { syncService.dependents } returns MutableStateFlow(emptyList())
            every { syncService.lastError } returns MutableStateFlow(null)
            every { syncService.childrenQuickMarks } returns MutableStateFlow(
                mapOf(SECOND_PERSON_UID to fixture.quickMarks.filter { it.targetUid == SECOND_PERSON_UID })
            )
            every { syncService.childrenDiaryEntries } returns MutableStateFlow(emptyMap())
            every { syncService.childrenDiaryDetails } returns
                MutableStateFlow<Map<String, List<DiaryEntryWithDetails>>>(emptyMap())
            every { syncService.childrenSymptomMarks } returns MutableStateFlow(
                mapOf(SECOND_PERSON_UID to fixture.evidence.symptomMarks.filter { it.targetUid == SECOND_PERSON_UID })
            )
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

            val viewModel = syncViewModel(profileStore = profileStore, personCache = profileStore, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, contextRepo = contextRepo, syncService = syncService)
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

    private data class AnalysisRecords(
        val markedDates: Set<String>,
        val severityByDate: Map<String, Int>,
        val healthEventsByDate: Map<String, Any?>,
        val medicationPeriods: List<MedicationPeriodDisplay>,
        val symptomIdsByDate: Map<String, List<Long>>
    )

    private fun analysisRecords(
        fixture: SeasonFixture,
        selected: OieStation,
        childMarks: List<SymptomMark>? = null
    ): AnalysisRecords {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            val diaryEntries = mockk<IDiaryEntryRepository>()
            val symptomCatalog = mockk<ISymptomCatalogRepository>()
            val dayMarks = mockk<IDayMarkRepository>()
            val medications = mockk<IMedicationRepository>()
            coEvery { symptomCatalog.getAllSymptomsOnce() } returns fixture.evidence.symptomRecords
            coEvery { dayMarks.getMarkedDatesInRange(any(), any(), any()) } answers {
                val (start, end, uid) = Triple(firstArg<String>(), secondArg<String>(), thirdArg<String?>())
                fixture.evidence.symptomMarks.filter { it.targetUid == uid && it.date in start..end }.map { it.date }
            }
            coEvery { diaryEntries.getEntriesInRange(any(), any(), any()) } answers {
                val (start, end, uid) = Triple(firstArg<String>(), secondArg<String>(), thirdArg<String?>())
                fixture.evidence.diaryEntries.filter { it.targetUid == uid && it.date in start..end }
            }
            coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), any()) } answers {
                val uid = thirdArg<String?>()
                val entryIds = fixture.evidence.diaryEntries.filter { it.targetUid == uid }.map { it.id }.toSet()
                fixture.evidence.diarySymptoms.filter { it.diaryEntryId in entryIds }
            }
            coEvery { diaryEntries.getAllergensInRange(any(), any(), any()) } returns fixture.allergens
            coEvery { diaryEntries.getEntriesWithSymptomsInRange(any(), any(), any(), any()) } returns emptyList()
            coEvery { medications.getMedicationEntriesInRange(any(), any(), any()) } returns fixture.evidence.medicationEntries
            coEvery { medications.getAllMedicationsOnce(any()) } returns fixture.evidence.medicationRecords

            val profileStore = mockk<UserProfileStore>(relaxed = true)
            every { profileStore.getSelectedStation() } returns selected
            every { profileStore.showSymptomsFlow } returns MutableStateFlow(true)

            val viewModel = analysisDataViewModel(
                diaryEntries = diaryEntries,
                symptomCatalog = symptomCatalog,
                dayMarks = dayMarks,
                medications = medications,
                profileStore = profileStore,
                clock = fixedClock,
                getMergedOieData = GetMergedOieDataUseCase(
                    oieRepo = FixedOieRepository(fixture),
                    forecastRepo = NoForecastRepository
                )
            )
            viewModel.setStation(selected)
            viewModel.setDateRange(SEASON_START_DATE, SEASON_END_DATE)
            if (childMarks != null) {
                viewModel.setShowOwnData(false)
                viewModel.setExternalSymptomData(childMarks, emptyList())
            }
            viewModel.fetchData()
            dispatcher.scheduler.advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue("analysis never finished loading: $state", !state.isLoading && !state.loadFailed)
            return AnalysisRecords(
                markedDates = state.symptomMarkedDates,
                severityByDate = state.symptomSeverityByDate,
                healthEventsByDate = state.healthEventsByDate,
                medicationPeriods = state.medicationPeriods,
                symptomIdsByDate = state.symptomIdsByDate
            )
        } finally {
            Dispatchers.resetMain()
        }
    }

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
