package ee.nano.ui.analysis

import androidx.lifecycle.SavedStateHandle
import ee.nano.sync.MARK_COLLECTIONS
import ee.nano.testsupport.daysAgo
import ee.nano.testsupport.today
import androidx.lifecycle.viewModelScope
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.usecase.GetMergedPollenDataUseCase
import ee.nano.testsupport.AppLogRule
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeForecastRepository
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.analysisDataViewModel
import ee.nano.testsupport.correlationViewModel
import ee.nano.testsupport.effectivenessTimelineViewModel
import ee.nano.testsupport.repoFile
import ee.nano.testsupport.selectedContextRepository
import ee.nano.util.DateUtils
import io.mockk.clearMocks
import io.mockk.coVerify
import io.mockk.every
import io.mockk.spyk
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisUiStateTest {

    @get:Rule
    val appLog = AppLogRule()

    private val dispatcher = UnconfinedTestDispatcher().also { Dispatchers.setMain(it) }
    private val collectors = mutableListOf<Job>()

    @After
    fun tearDown() {
        collectors.forEach { it.cancel() }
        Dispatchers.resetMain()
    }

    private val today = DateUtils.today()
    private val yesterday = DateUtils.daysAgo(1)
    private val profile = FakeUserProfileRepository(PollenStation.TALLINN)
    private val context = selectedContextRepository(profile)
    private val sync = FakeSyncRoles()
    private val clock = TestClock("2026-08-14T00:00:00Z")
    private val pollen = GetMergedPollenDataUseCase(FakePollenRepository(emptyList()), FakeForecastRepository(), clock)
    private val sneeze = SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧")

    private fun dataViewModel(savedState: SavedStateHandle = SavedStateHandle()) = analysisDataViewModel(
        symptomCatalog = FakeSymptomCatalogRepository(listOf(sneeze)),
        profileStore = profile,
        sync = sync,
        clock = clock,
        getMergedPollenData = pollen,
        contextRepo = context,
        savedState = savedState
    )

    private fun detail(id: Long, date: String, symptoms: List<DiarySymptom> = emptyList(), records: List<SymptomRecord> = emptyList()) =
        DiaryEntryWithDetails(
            entry = DiaryEntry(id = id, date = date),
            symptoms = symptoms,
            allergens = listOf(AllergenEntry(diaryEntryId = id, name = "Kass", category = AllergenCategory.ANIMAL, severity = 4)),
            symptomRecords = records
        )

    @Test
    fun `the state says when a child's synced records have arrived, so the export sheet waits for them`() {
        sync.currentUid.value = "me"
        val vm = dataViewModel()
        collectors += vm.viewModelScope.launch { vm.uiState.collect {} }
        val childKey = "child:kid"
        assertFalse(vm.uiState.value.exportReadiness.isSynced(childKey))

        sync.linkedChildrenLoaded.value = true
        MARK_COLLECTIONS.forEach { sync.settledListenerKeys.value = sync.settledListenerKeys.value + "$childKey:$it" }

        assertTrue(vm.uiState.value.exportReadiness.isSynced(childKey))
        assertFalse("own data waits for its own six collections", vm.uiState.value.exportReadiness.isSynced("self"))
        MARK_COLLECTIONS.forEach { sync.settledListenerKeys.value = sync.settledListenerKeys.value + "self:$it" }
        assertTrue("without any linked parent", vm.uiState.value.exportReadiness.isSynced("self"))
        sync.currentUid.value = null
        assertTrue("signed out nothing is waited for", vm.uiState.value.exportReadiness.allSynced(listOf("self", childKey)))
    }

    @Test
    fun `a selected child's marks, entries, allergens and medication feed Tabel and Trendid, no one else's`() {
        val mark = SymptomMark(id = 1, date = today)
        val med = MedicationEntry(id = 1, medicationId = 5, startDate = yesterday)
        val snapshot = AnalysisSyncedSnapshot(
            context = SelectedAppContext(activePerson = PersonTarget.LinkedChild("kid")),
            childrenSymptomMarks = mapOf("kid" to listOf(mark), "other" to listOf(SymptomMark(id = 2, date = yesterday))),
            childrenDiaryEntries = mapOf("kid" to listOf(DiaryEntry(id = 3, date = today))),
            childrenDiaryDetails = mapOf("kid" to listOf(detail(3, today))),
            childrenMedicationEntries = mapOf("kid" to listOf(med)),
            childrenMedicationRecords = mapOf("kid" to listOf(MedicationRecord(id = 5, name = "Zyrtec")))
        )

        val feed = analysisDataFeed(snapshot, listOf(sneeze))

        assertFalse(snapshot.showOwnData)
        assertEquals(listOf(mark), feed.externalMarks)
        assertEquals(listOf(3L), feed.externalEntries.map { it.id })
        assertEquals("Kass", feed.childAllergensByDate.getValue(today).single().name)
        assertEquals(listOf(med), feed.externalMedicationEntries)
        assertEquals("Zyrtec", feed.externalMedicationRecords.single().name)
        assertTrue("no own records synced", feed.ownRemote.marks.isEmpty() && feed.ownRemote.diary.isEmpty())
    }

    @Test
    fun `a selected dependent's marks and medication feed both tabs`() {
        val mark = SymptomMark(id = 1, date = today)
        val snapshot = AnalysisSyncedSnapshot(
            context = SelectedAppContext(activePerson = PersonTarget.ManagedDependent("dep")),
            dependentSymptomMarks = mapOf("dep" to listOf(mark)),
            dependentMedicationEntries = mapOf("dep" to listOf(MedicationEntry(id = 1, medicationId = 5, startDate = today)))
        )

        assertEquals(listOf(mark), snapshot.externalMarks)
        assertEquals(setOf("dep"), snapshot.selectedDependentIds)
        assertEquals(1, analysisDataFeed(snapshot, listOf(sneeze)).externalMedicationEntries.size)
    }

    @Test
    fun `own remote data counts without a linked parent and stays per entry`() {
        val own = SymptomMark(id = 9, date = today)
        val snapshot = AnalysisSyncedSnapshot(
            remoteOwnSymptomMarks = listOf(own),
            remoteOwnDiaryEntries = listOf(DiaryEntry(id = 4, date = today)),
            remoteOwnDiaryDetails = listOf(detail(4, today), DiaryEntryWithDetails(DiaryEntry(id = 5, date = today), emptyList(), emptyList()))
        )

        val feed = analysisDataFeed(snapshot, listOf(sneeze))
        assertEquals(listOf(own), feed.ownRemote.marks)
        assertEquals("a bare entry is fed too, so its change reloads", listOf(4L, 5L), feed.ownRemote.diary.map { it.entry.id })
        val entry = feed.ownRemote.diary.first()
        assertEquals(4L, entry.entry.id)
        assertEquals("Kass", entry.allergens.single().name)
        assertTrue(feed.externalEntries.isEmpty())
    }

    @Test
    fun `a synced symptom this phone does not know gets a synthetic id and its record`() {
        val custom = SymptomRecord(id = 77, nameEt = "Silmade sügelus", icon = "👁", isCustom = true)
        val snapshot = AnalysisSyncedSnapshot(
            context = SelectedAppContext(activePerson = PersonTarget.LinkedChild("kid")),
            childrenDiaryDetails = mapOf(
                "kid" to listOf(detail(3, today, listOf(DiarySymptom(3, 77, 4), DiarySymptom(3, 1, 2)), listOf(custom, sneeze)))
            )
        )

        val feed = analysisDataFeed(snapshot, listOf(sneeze))

        val added = feed.syncedSymptomRecords.single()
        assertEquals(SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID, added.id)
        assertEquals(listOf(added.id, 1L), feed.childSymptomIdsByDate.getValue(today))
        assertEquals(4, feed.childDiarySymptomsByDate.getValue(today).first().severity)
    }

    @Test
    fun `the first value is built from the sources of now, before anyone collects`() {
        sync.linkedChildren.value = listOf(LinkedChild("kid", "Mia", "🐱", 0))
        context.transformContext { it.copy(activePerson = PersonTarget.LinkedChild("kid"), monitoredSymptomIds = setOf(3L)) }

        val state = dataViewModel().uiState.value

        assertEquals(PersonTarget.LinkedChild("kid"), state.selectedContext.activePerson)
        assertEquals(setOf(3L), state.monitoredSymptomIds)
        assertEquals("Mia", state.linkedChildren.single().nickname)
    }

    @Test
    fun `refreshing after the pipeline stopped gives the context of now`() {
        val vm = dataViewModel()
        context.transformContext { it.copy(station = PollenStation.TARTU) }

        assertEquals(PollenStation.TALLINN, vm.uiState.value.selectedContext.station)
        assertEquals(PollenStation.TARTU, vm.refreshUiState().value.selectedContext.station)
    }

    @Test
    fun `the period, city and person reach the data only while Analüüs collects it`() {
        val vm = dataViewModel()
        val start = DateUtils.daysAgo(6)
        context.transformContext { it.copy(dateRange = DateRange.of(start, today), station = PollenStation.TARTU) }

        assertEquals("away, nothing is loaded for the new period", DateUtils.daysAgo(29), vm.dataState.value.startDate)

        collectors += vm.viewModelScope.launch { vm.uiState.collect {} }

        assertEquals(start, vm.dataState.value.startDate)
        assertEquals(PollenStation.TARTU, vm.dataState.value.selectedStation)
        assertEquals(start, vm.uiState.value.data.startDate)
    }

    @Test
    fun `another last measured day refetches Tabel and Trendid, the same day does not`() {
        val dayMarks = FakeDayMarkRepository()
        val vm = analysisDataViewModel(
            symptomCatalog = FakeSymptomCatalogRepository(listOf(sneeze)),
            dayMarks = dayMarks,
            profileStore = profile,
            sync = sync,
            clock = clock,
            getMergedPollenData = pollen,
            contextRepo = context
        )
        collectors += vm.viewModelScope.launch { vm.uiState.collect {} }
        assertTrue(vm.dataState.value.symptomMarkedDates.isEmpty())
        kotlinx.coroutines.runBlocking { dayMarks.insertSymptomMark(SymptomMark(date = yesterday)) }

        vm.refetchOnMeasuredDayChange(context.selectedContext.value.lastMeasuredDate)
        assertTrue("the same day: no refetch", vm.dataState.value.symptomMarkedDates.isEmpty())

        context.transformContext { it.copy(lastMeasuredDate = yesterday) }
        assertEquals(setOf(yesterday), vm.dataState.value.symptomMarkedDates)

        kotlinx.coroutines.runBlocking { dayMarks.insertSymptomMark(SymptomMark(date = today)) }
        vm.refetchOnMeasuredDayChange(yesterday)
        assertEquals("the same day again: no refetch", setOf(yesterday), vm.dataState.value.symptomMarkedDates)
    }

    @Test
    fun `a selected child's synced marks reach Tabel and Trendid through the feed, and a refresh applies a change made away`() {
        sync.childrenSymptomMarks.value = mapOf("kid" to listOf(SymptomMark(id = 1, date = today)))
        val vm = dataViewModel()
        assertTrue(vm.dataState.value.symptomMarkedDates.isEmpty())

        context.transformContext { it.copy(activePerson = PersonTarget.LinkedChild("kid")) }
        assertTrue(vm.dataState.value.symptomMarkedDates.isEmpty())
        vm.refreshUiState()

        assertEquals(setOf(today), vm.dataState.value.symptomMarkedDates)
        assertEquals(setOf(today), vm.uiState.value.data.symptomMarkedDates)
    }

    @Test
    fun `a view model made for a selected child loads the child's period and rows from its first load`() {
        sync.childrenSymptomMarks.value = mapOf("kid" to listOf(SymptomMark(id = 1, date = yesterday)))
        val start = DateUtils.daysAgo(6)
        context.transformContext {
            it.copy(activePerson = PersonTarget.LinkedChild("kid"), dateRange = DateRange.of(start, today), station = PollenStation.TARTU)
        }

        val data = dataViewModel().dataState.value

        assertEquals(start, data.startDate)
        assertEquals(PollenStation.TARTU, data.selectedStation)
        assertEquals(setOf(yesterday), data.symptomMarkedDates)
    }

    @Test
    fun `a person switch loads Kattuvused once, with the new person, period and synced rows together`() {
        val catalog = spyk(FakeSymptomCatalogRepository(listOf(sneeze)))
        val vm = correlationViewModel(symptomCatalog = catalog, getMergedPollenData = pollen, contextRepo = context, sync = sync)
        collectors += vm.viewModelScope.launch { vm.uiState.collect {} }
        clearMocks(catalog, answers = false)

        sync.childrenSymptomMarks.value = mapOf("kid" to listOf(SymptomMark(id = 1, date = today)))
        context.transformContext { it.copy(activePerson = PersonTarget.LinkedChild("kid"), dateRange = DateRange.of(DateUtils.daysAgo(6), today)) }

        coVerify(exactly = 1) { catalog.getAllSymptomsOnce() }
        assertEquals(1, (vm.uiState.value as CorrelationUiState.Ready).result.markedDayCount)
    }

    @Test
    fun `an expanded header is saved and a rebuilt view model shows it expanded`() {
        val handle = SavedStateHandle()
        dataViewModel(handle).setHeaderExpanded(true)

        val restored = dataViewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))

        assertTrue(restored.uiState.value.headerExpanded)
    }

    @Test
    fun `Kattuvused reads the selected child's synced marks itself, only while collected`() {
        val vm = correlationViewModel(getMergedPollenData = pollen, contextRepo = context, sync = sync)
        val before = vm.uiState.value
        sync.childrenSymptomMarks.value = mapOf("kid" to listOf(SymptomMark(id = 1, date = today)))
        context.transformContext { it.copy(activePerson = PersonTarget.LinkedChild("kid")) }

        assertSame("away, nothing reloads", before, vm.uiState.value)

        collectors += vm.viewModelScope.launch { vm.uiState.collect {} }

        assertEquals(1, (vm.uiState.value as CorrelationUiState.Ready).result.markedDayCount)
    }

    @Test
    fun `the timeline's one state carries the open day and follows the load`() {
        val useCase = mockk<GetEffectivenessTimelineUseCase>(relaxed = true)
        every { useCase.observeEvidenceChanges(any()) } returns emptyFlow()
        val vm = effectivenessTimelineViewModel(useCase, context)
        collectors += vm.viewModelScope.launch { vm.uiState.collect {} }
        val day = mockk<DailyEffectiveness>(relaxed = true)

        vm.selectDay(day)

        assertEquals(day, vm.uiState.value.selectedDay)
        assertEquals(vm.timelineState.value, vm.uiState.value.timeline)
        vm.selectDay(null)
        assertNull(vm.refreshUiState().value.selectedDay)
    }

    @Test
    fun `the route collects only the view models' states and the shell makes them on Analüüs's first visit`() {
        val route = repoFile("shared/src/commonMain/kotlin/ee/nano/ui/analysis/CorrelationSectionContent.kt").readText()
        val data = repoFile("shared/src/commonMain/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt").readText()
        val kattuvused = repoFile("shared/src/commonMain/kotlin/ee/nano/ui/analysis/CorrelationContent.kt").readText()
        val shell = repoFile("shared/src/commonMain/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()

        assertEquals(3, Regex("""\.collectAsStateWithLifecycle\(\)""").findAll(route).count())
        listOf(route, data, kattuvused).forEach { source ->
            assertFalse(Regex("""syncViewModel\??\.\w+\??\.collectAsState""").containsMatchIn(source))
            assertFalse(Regex("""\bset(External\w*|OwnRemoteData|ShowOwnData|ActiveTargetUid|DateRange|SyncedSymptomRecords)\(""").containsMatchIn(source))
        }
        assertFalse(kattuvused.contains("collectAsState"))
        assertFalse(data.contains("collectAsState"))
        assertFalse(Regex("""val\s+\w+\s*:\s*(AnalysisDataViewModel|CorrelationViewModel)\s*=\s*metroViewModel""").containsMatchIn(shell))
        assertTrue(shell.contains("dataViewModel = metroViewModel<AnalysisDataViewModel>()"))
        assertTrue(shell.contains("timelineViewModel = metroViewModel<EffectivenessTimelineViewModel>()"))
    }
}
