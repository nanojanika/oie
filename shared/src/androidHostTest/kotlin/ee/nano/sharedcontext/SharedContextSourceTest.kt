package ee.nano.sharedcontext

import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.repoFile
import ee.nano.testsupport.repoPath
import ee.nano.ui.common.shouldShowOwnPersonChip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SharedContextSourceTest {

    @Test
    fun `sync view model exposes selected context immutably`() {
        val source = sourceFile("src/main/kotlin/ee/nano/sync/SyncViewModel.kt").readText()
        val selection = sourceFile("src/main/kotlin/ee/nano/sync/PersonSelectionState.kt").readText()

        assertTrue(selection.contains("private val _selectedContext = MutableStateFlow"))
        assertTrue(selection.contains("val selectedContext: StateFlow<SelectedAppContext> = _selectedContext.asStateFlow()"))
        assertTrue(source.contains("val selectedContext: StateFlow<SelectedAppContext> = selection.selectedContext"))
        assertFalse(source.contains("val selectedContext: MutableStateFlow<SelectedAppContext>"))
        assertFalse(selection.contains("val selectedContext: MutableStateFlow<SelectedAppContext>"))
    }

    @Test
    fun `no screen takes SyncViewModel, only the shell that makes it`() {
        val uiRoot = repoFile("shared/src/commonMain/kotlin/ee/nano/ui")
        val readers = (
            listOf(uiRoot) +
                listOf("shared/src/androidMain/kotlin/ee/nano/ui", "shared/src/iosMain/kotlin/ee/nano/ui").map(::repoPath).filter { it.isDirectory } +
                repoFile("androidApp/src/main/kotlin")
            ).asSequence()
            .flatMap { it.walkTopDown() }
            .filter { it.isFile && it.extension == "kt" && it.name != "AppShell.kt" }
            .filter { file -> SYNC_VIEW_MODEL_USE.containsMatchIn(file.readText()) }
            .map { it.name }
            .toList()
        assertEquals(emptyList<String>(), readers)
        val shell = sourceFile("src/main/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()
        assertFalse("the shell hands lambdas, not the view model", Regex("""syncVm\s*=\s*syncVm|syncViewModel\s*=""").containsMatchIn(shell))
        assertFalse(uiRoot.resolve("common/SyncReadiness.kt").exists())
    }

    @Test
    fun `location buttons carry an always-visible explanation, emitted exactly once`() {
        val controls = sourceFile("src/main/kotlin/ee/nano/ui/common/SharedContextExpandedControls.kt").readText()
        val key = "\"context.place_info\""

        assertEquals("the explanation must be emitted exactly once", 1, Regex(Regex.escape(key)).findAll(controls).count())
        val otherUsers = MAIN_SOURCE_ROOTS.map(::repoFile).asSequence()
            .flatMap { it.walkTopDown() }
            .filter { it.isFile && it.extension == "kt" && key in it.readText() }
            .map { it.name }
            .filterNot { it == "SharedContextExpandedControls.kt" || it == "CommonStrings.kt" }
            .toList()
        assertEquals("the explanation is rendered outside the expanded controls and the location menu", listOf("SharedContextMenus.kt"), otherUsers)
        val menus = sourceFile("src/main/kotlin/ee/nano/ui/common/SharedContextMenus.kt").readText()
        assertEquals("the location menu must explain the choice exactly once", 1, Regex(Regex.escape(key)).findAll(menus).count())
        assertTrue("the explanation must follow the station rows", menus.indexOf(key) > menus.indexOf("onSelectedStationChanged(station)"))

        assertTrue(
            "the explanation must sit directly under an `if (showPlace)` guard",
            Regex("""if\s*\(\s*showPlace\s*\)\s*\{\s*Text\(\s*text\s*=\s*AppStrings\.get\(\s*${Regex.escape(key)}""")
                .containsMatchIn(controls)
        )

        val lineAt = controls.indexOf(key)
        val rowAt = controls.lastIndexOf("Row(", controls.indexOf(".horizontalScroll(rememberScrollState())"))
        val dialogsAt = controls.indexOf("if (showDateRange && showStartDatePicker)")
        assertTrue("layout anchors not found - the placement check would be vacuous", rowAt >= 0 && dialogsAt >= 0)
        fun depthAt(index: Int) = controls.substring(0, index).let { it.count { c -> c == '{' } - it.count { c -> c == '}' } }
        assertEquals("the explanation must be a sibling of the chip Row, under showPlace alone", depthAt(rowAt) + 1, depthAt(lineAt))
        assertTrue("the explanation must follow the chip Row", lineAt > controls.indexOf("onSelectedStationChanged(station)"))
        assertTrue("the explanation must precede the date picker dialogs", lineAt < dialogsAt)
    }

    @Test
    fun `legacy person actions delegate to one active person target`() {
        val source = sourceFile("src/main/kotlin/ee/nano/sync/PersonSelectionState.kt").readText()

        assertTrue(source.contains("fun setActivePerson(target: PersonTarget)"))
        assertTrue(source.contains("setActivePerson(PersonTarget.Self)"))
        assertTrue(source.contains("setActivePerson(PersonTarget.LinkedChild(uid))"))
        assertTrue(source.contains("setActivePerson(PersonTarget.ManagedDependent(uid))"))
    }

    @Test
    fun `normal person chip surfaces use exclusive person selection`() {
        val childFilter = sourceFile("src/main/kotlin/ee/nano/ui/diary/ChildFilterBar.kt").readText()
        val pollen = sourceFile("src/main/kotlin/ee/nano/ui/pollen/PollenSectionContent.kt").readText()
        val diary = sourceFile("src/main/kotlin/ee/nano/ui/diary/CalendarSectionContent.kt").readText()
        val sharedControls = sourceFile("src/main/kotlin/ee/nano/ui/common/SharedContextExpandedControls.kt").readText()

        assertTrue(childFilter.contains("onSelectPerson(null)"))
        assertTrue(childFilter.contains("onSelectPerson(child.uid)"))
        assertTrue(childFilter.contains("onSelectPerson(dep.id)"))
        assertTrue(sharedControls.contains("onSelectPerson = onPersonTargetChanged"))
        assertFalse(childFilter.contains("toggleChildSelection("))
        assertFalse(childFilter.contains("toggleDependentSelection("))

        assertTrue(pollen.contains("SharedContextExpandedControls("))
        val shell = sourceFile("src/main/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()
        assertTrue(pollen.contains("onPersonTargetChanged = { onEvent(PollenEvent.PersonSelected(it)) }"))
        assertTrue(pollen.contains("is PollenEvent.PersonSelected -> selection.selectPerson(event.uid)"))
        assertTrue(diary.contains("onPersonTargetChanged = { targetId -> selection.selectPerson(targetId) }"))
        assertTrue(shell.contains("override fun selectPerson(uid: String?) = syncVm.selectExclusivePerson(uid)"))
        assertFalse(pollen.contains("toggleChildSelection("))
        assertFalse(pollen.contains("toggleDependentSelection("))
    }

    @Test
    fun `shared controls hide own chip until local profile setup is complete`() {
        val sharedControls = sourceFile("src/main/kotlin/ee/nano/ui/common/SharedContextExpandedControls.kt").readText()

        assertFalse(shouldShowOwnPersonChip(UserProfile(nickname = "")))
        assertFalse(shouldShowOwnPersonChip(UserProfile(nickname = "   ")))
        assertTrue(shouldShowOwnPersonChip(UserProfile(nickname = "Mari")))
        assertTrue(sharedControls.contains("showOwnChip = shouldShowOwnPersonChip(profile)"))
        assertFalse(sharedControls.contains("showOwnChip = true"))

        assertTrue(sharedControls.contains("linkedChildren = linkedChildren"))
        assertTrue(sharedControls.contains("dependents = dependents"))
        assertTrue(sharedControls.contains("onSelectPerson = onPersonTargetChanged"))
    }

    @Test
    fun `shared context summary and accessibility semantics are wired`() {
        val summary = sourceFile("src/main/kotlin/ee/nano/ui/common/SharedContextSummary.kt").readText()
        val pollen = sourceFile("src/main/kotlin/ee/nano/ui/pollen/PollenSectionContent.kt").readText()
        val analysis = sourceFile("src/main/kotlin/ee/nano/ui/analysis/CorrelationSectionContent.kt").readText()
        val diary = sourceFile("src/main/kotlin/ee/nano/ui/diary/CalendarSectionView.kt").readText()
        val forecast = sourceFile("src/main/kotlin/ee/nano/ui/forecast/PollenForecastSectionContent.kt").readText()

        assertTrue(summary.contains("contentDescription = labels.announcement"))
        assertTrue(summary.contains("fun CompactSharedContextSummary("))
        assertTrue(pollen.contains("CompactSharedContextSummary("))
        assertTrue(analysis.contains("CompactSharedContextSummary("))
        assertTrue(diary.contains("SharedContextMenus("))
        assertFalse(diary.contains("CompactSharedContextSummary("))
        assertFalse("the diary has no panel that could move the calendar", diary.contains("SharedContextExpandedControls("))
        assertTrue(forecast.contains("CompactSharedContextSummary("))
        assertTrue(forecast.contains("showPeriod = false"))
        assertFalse(forecast.contains("ForecastDaySelector("))
        assertFalse(forecast.contains("onSelectDay = viewModel::selectDay"))
        assertFalse(pollen.contains("context.edit"))
        assertFalse(analysis.contains("context.edit"))
    }

    @Test
    fun `the context chips are the only header toggle and carry no pencil`() {
        val summary = sourceFile("src/main/kotlin/ee/nano/ui/common/SharedContextSummary.kt").readText()
        val screens = listOf(
            "src/main/kotlin/ee/nano/ui/pollen/PollenSectionContent.kt",
            "src/main/kotlin/ee/nano/ui/analysis/CorrelationSectionContent.kt",
            "src/main/kotlin/ee/nano/ui/forecast/PollenForecastSectionContent.kt"
        ).associateWith { sourceFile(it).readText() }

        assertFalse(summary.contains("Icons.Default.Edit"))
        assertFalse(summary.contains("filled.Edit"))
        assertTrue(summary.contains("AppIcons.ExpandLess else AppIcons.ExpandMore"))
        screens.forEach { (path, source) ->
            assertTrue(path, source.contains("onToggleExpanded = {"))
            assertFalse(path, source.contains("expand_header"))
            assertFalse(path, source.contains("collapse_header"))
            assertFalse(path, source.contains("AppIcons.ExpandMore"))
        }
    }

    @Test
    fun `the diary header opens a menu per chip and keeps no expanded state`() {
        val diary = sourceFile("src/main/kotlin/ee/nano/ui/diary/CalendarSectionView.kt").readText()
        val menuPersons = sourceFile("src/main/kotlin/ee/nano/ui/common/ContextMenuRows.kt").readText()

        assertFalse(diary.contains("onToggleExpanded = {"))
        assertFalse(diary.contains("AnimatedVisibility"))
        assertFalse(diary.contains("AppIcons.ExpandMore"))
        assertTrue(diary.contains("onPersonTargetChanged = actions.onPersonTargetChanged"))
        assertTrue(diary.contains("onSelectedStationChanged = actions.onSelectedStationChanged"))
        assertTrue(menuPersons.contains("takeIf { shouldShowOwnPersonChip(profile) }"))
        val diaryStateHolders = listOf("CalendarViewModel.kt", "CalendarScreenState.kt", "CalendarSectionContract.kt", "CalendarSectionContent.kt")
        diaryStateHolders.forEach { name ->
            assertFalse(name, sourceFile("src/main/kotlin/ee/nano/ui/diary/$name").readText().contains("headerExpanded", ignoreCase = true))
        }
    }

    @Test
    fun `place and period propagate through shared context`() {
        val analysis = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt").readText()
        val forecast = sourceFile("src/main/kotlin/ee/nano/ui/forecast/PollenForecastSectionContent.kt").readText()
        val pollen = sourceFile("src/main/kotlin/ee/nano/ui/pollen/PollenSectionContent.kt").readText()
        val sharedControls = sourceFile("src/main/kotlin/ee/nano/ui/common/SharedContextExpandedControls.kt").readText()

        assertTrue(sharedControls.contains("onSharedDateRangeChanged("))
        assertTrue(sharedControls.contains("onSelectedStationChanged("))
        val shell = sourceFile("src/main/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()
        assertTrue(pollen.contains("onSharedDateRangeChanged = { s, e, u -> onEvent(PollenEvent.SharedRangeChanged(s, e, u)) }"))
        assertTrue(pollen.contains("is PollenEvent.SharedRangeChanged -> selection.setRange(event.start, event.end, event.useCustom)"))
        assertTrue(pollen.contains("onSelectedStationChanged = { onEvent(PollenEvent.StationSelected(it)) }"))
        assertTrue(pollen.contains("is PollenEvent.StationSelected -> selection.selectStation(event.station)"))
        assertTrue(shell.contains("syncVm.setSharedDateRange(start, end, useCustom)"))
        assertTrue(shell.contains("override fun selectStation(station: PollenStation) = syncVm.setSelectedStation(station)"))
        val analysisVm = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisDataViewModel.kt").readText()
        assertTrue(analysisVm.contains("if (range.isComplete) setDateRange(range.startIso.orEmpty(), range.endIso.orEmpty())"))
        assertTrue(analysisVm.contains("setStation(context.station)"))
        assertFalse(analysis.contains("LaunchedEffect(selectedContext"))
        val forecastVm = sourceFile("src/main/kotlin/ee/nano/ui/forecast/PollenForecastViewModel.kt").readText()
        assertTrue(forecastVm.contains("followCity(PollenForecastLocation.fromStation(station))"))
        assertTrue(forecast.contains("onSelectedStationChanged = { onEvent(ForecastEvent.StationSelected(it)) }"))
        assertTrue(forecast.contains("is ForecastEvent.StationSelected -> selection.selectStation(event.station)"))
    }

    @Test
    fun `latest measured date propagation is station scoped`() {
        val appShell = sourceFile("src/main/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()
        val pollenVm = sourceFile("src/main/kotlin/ee/nano/ui/pollen/PollenViewModel.kt").readText()
        val forecastVm = sourceFile("src/main/kotlin/ee/nano/ui/forecast/PollenForecastViewModel.kt").readText()
        val useCase = sourceFile("src/main/kotlin/ee/nano/domain/usecase/UpdateMeasuredDateUseCase.kt").readText()

        assertTrue(pollenVm.contains("val station: PollenStation"))
        assertFalse(pollenVm.contains("PollenForecastLocation.fromStation(station)"))
        assertFalse(appShell.contains("setLastMeasuredDate"))
        assertTrue(pollenVm.contains("updateMeasuredDate.setLastMeasuredDate(state.lastMeasuredDate, state.station)"))
        val syncVm = sourceFile("src/main/kotlin/ee/nano/sync/SyncViewModel.kt").readText()
        assertTrue(syncVm.contains("updateMeasuredDate.setLastMeasuredDate(loadMeasured.latestMeasuredDay(preset, station), station)"))
        assertTrue(pollenVm.contains("loadMeasured.latestMeasuredDay(preset, station, refresh)"))
        assertTrue(forecastVm.contains("setLastMeasuredDate(date, station)"))
        assertTrue(useCase.contains("accepted = current.station == station"))
    }

    @Test
    fun `compact landscape date picker uses input mode and date ranges normalize`() {
        val datePicker = sourceFile("src/main/kotlin/ee/nano/ui/common/DatePickerUtils.kt").readText()
        val dateRange = sourceFile("src/main/kotlin/ee/nano/domain/model/DateRange.kt").readText()
        val pollenVm = sourceFile("src/main/kotlin/ee/nano/ui/pollen/PollenViewModel.kt").readText()
        val analysisVm = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisDataViewModel.kt").readText()

        assertTrue(datePicker.contains("if (compactHeight) DisplayMode.Input else DisplayMode.Picker"))
        assertTrue(dateRange.contains("fun normalized()"))
        assertTrue(pollenVm.contains("DateRange.of(start, end)"))
        assertTrue(analysisVm.contains("DateRange.of(start, end)"))
    }

    private fun sourceFile(relativePath: String): File =
        repoFile("shared/src/commonMain/kotlin/" + relativePath.removePrefix("src/main/kotlin/"))

    private companion object {
        val MAIN_SOURCE_ROOTS = listOf(
            "shared/src/commonMain/kotlin",
            "shared/src/androidMain/kotlin",
            "shared/src/iosMain/kotlin",
            "androidApp/src/main/kotlin",
        )

        val SYNC_VIEW_MODEL_USE =
            Regex("""import ee\.nano\.sync\.SyncViewModel|:\s*SyncViewModel\b|<SyncViewModel>|\bee\.nano\.sync\.SyncViewModel\b|\bSyncViewModel\s*\(""")
    }
}
