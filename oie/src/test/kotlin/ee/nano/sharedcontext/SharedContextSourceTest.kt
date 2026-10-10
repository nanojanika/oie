package ee.nano.sharedcontext

import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.repoFile
import ee.nano.ui.common.shouldShowOwnPersonChip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SharedContextSourceTest {

    @Test
    fun `shared controls hide own chip until local profile setup is complete`() {
        val sharedControls = sourceFile("src/main/kotlin/ee/nano/ui/common/SharedContextExpandedControls.kt").readText()

        assertFalse(shouldShowOwnPersonChip(UserProfile(nickname = "")))
        assertFalse(shouldShowOwnPersonChip(UserProfile(nickname = "")))
        assertTrue(shouldShowOwnPersonChip(UserProfile(nickname = "Mari")))
        assertTrue(sharedControls.contains("showOwnChip = shouldShowOwnPersonChip(profile)"))
        assertFalse(sharedControls.contains("showOwnChip = true"))

        assertTrue(sharedControls.contains("linkedChildren = linkedChildren"))
        assertTrue(sharedControls.contains("dependents = dependents"))
        assertTrue(sharedControls.contains("onSelectPerson = onPersonTargetChanged"))
    }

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
        val uiRoot = repoFile("oie/src/main/kotlin/ee/nano/ui")
        val readers = uiRoot.walkTopDown()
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
        val mainRoot = repoFile("oie/src/main/kotlin")
        val otherUsers = mainRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && key in it.readText() }
            .map { it.name }
            .filterNot { it == "SharedContextExpandedControls.kt" || it == "CommonStrings.kt" }
            .toList()
        assertEquals("the explanation is rendered outside the expanded controls", emptyList<String>(), otherUsers)

        assertTrue(
            "the explanation must sit directly under an `if (showPlace)` guard",
            Regex("""if\s*\(\s*showPlace\s*\)\s*\{\s*Text\(\s*text\s*=\s*AppStrings\.get\(\s*${Regex.escape(key)}""")
                .containsMatchIn(controls)
        )

        val lineAt = controls.indexOf(key)
        val rowAt = controls.indexOf("Date & Place row")
        val dialogsAt = controls.indexOf("Date picker dialogs")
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
        val oie = sourceFile("src/main/kotlin/ee/nano/ui/oie/OieSectionContent.kt").readText()
        val diary = sourceFile("src/main/kotlin/ee/nano/ui/diary/CalendarSectionContent.kt").readText()
        val sharedControls = sourceFile("src/main/kotlin/ee/nano/ui/common/SharedContextExpandedControls.kt").readText()

        assertTrue(childFilter.contains("onSelectPerson(null)"))
        assertTrue(childFilter.contains("onSelectPerson(child.uid)"))
        assertTrue(childFilter.contains("onSelectPerson(dep.id)"))
        assertTrue(sharedControls.contains("onSelectPerson = onPersonTargetChanged"))
        assertFalse(childFilter.contains("toggleChildSelection("))
        assertFalse(childFilter.contains("toggleDependentSelection("))

        assertTrue(oie.contains("SharedContextExpandedControls("))
        val shell = sourceFile("src/main/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()
        assertTrue(oie.contains("onPersonTargetChanged = { onEvent(OieEvent.PersonSelected(it)) }"))
        assertTrue(oie.contains("is OieEvent.PersonSelected -> selection.selectPerson(event.uid)"))
        assertTrue(diary.contains("onPersonTargetChanged = { targetId -> selection.selectPerson(targetId) }"))
        assertTrue(shell.contains("override fun selectPerson(uid: String?) = syncVm.selectExclusivePerson(uid)"))
        assertFalse(oie.contains("toggleChildSelection("))
        assertFalse(oie.contains("toggleDependentSelection("))
    }

    @Test
    fun `shared context summary and accessibility semantics are wired`() {
        val summary = sourceFile("src/main/kotlin/ee/nano/ui/common/SharedContextSummary.kt").readText()
        val oie = sourceFile("src/main/kotlin/ee/nano/ui/oie/OieSectionContent.kt").readText()
        val analysis = sourceFile("src/main/kotlin/ee/nano/ui/analysis/CorrelationSectionContent.kt").readText()
        val diary = sourceFile("src/main/kotlin/ee/nano/ui/diary/CalendarSectionView.kt").readText()
        val forecast = sourceFile("src/main/kotlin/ee/nano/ui/forecast/OieForecastSectionContent.kt").readText()

        assertTrue(summary.contains("contentDescription = labels.announcement"))
        assertTrue(summary.contains("fun CompactSharedContextSummary("))
        assertTrue(oie.contains("CompactSharedContextSummary("))
        assertTrue(analysis.contains("CompactSharedContextSummary("))
        assertTrue(diary.contains("CompactSharedContextSummary("))
        assertTrue(forecast.contains("CompactSharedContextSummary("))
        assertTrue(forecast.contains("showPeriod = false"))
        assertFalse(forecast.contains("ForecastDaySelector("))
        assertFalse(forecast.contains("onSelectDay = viewModel::selectDay"))
        assertFalse(oie.contains("context.edit"))
        assertFalse(analysis.contains("context.edit"))
    }

    @Test
    fun `place and period propagate through shared context`() {
        val analysis = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisDataScreen.kt").readText()
        val forecast = sourceFile("src/main/kotlin/ee/nano/ui/forecast/OieForecastSectionContent.kt").readText()
        val oie = sourceFile("src/main/kotlin/ee/nano/ui/oie/OieSectionContent.kt").readText()
        val sharedControls = sourceFile("src/main/kotlin/ee/nano/ui/common/SharedContextExpandedControls.kt").readText()

        assertTrue(sharedControls.contains("onSharedDateRangeChanged("))
        assertTrue(sharedControls.contains("onSelectedStationChanged("))
        val shell = sourceFile("src/main/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()
        assertTrue(oie.contains("onSharedDateRangeChanged = { s, e, u -> onEvent(OieEvent.SharedRangeChanged(s, e, u)) }"))
        assertTrue(oie.contains("is OieEvent.SharedRangeChanged -> selection.setRange(event.start, event.end, event.useCustom)"))
        assertTrue(oie.contains("onSelectedStationChanged = { onEvent(OieEvent.StationSelected(it)) }"))
        assertTrue(oie.contains("is OieEvent.StationSelected -> selection.selectStation(event.station)"))
        assertTrue(shell.contains("syncVm.setSharedDateRange(start, end, useCustom)"))
        assertTrue(shell.contains("override fun selectStation(station: OieStation) = syncVm.setSelectedStation(station)"))
        val analysisVm = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisDataViewModel.kt").readText()
        assertTrue(analysisVm.contains("if (range.isComplete) setDateRange(range.startIso.orEmpty(), range.endIso.orEmpty())"))
        assertTrue(analysisVm.contains("setStation(context.station)"))
        assertFalse(analysis.contains("LaunchedEffect(selectedContext"))
        val forecastVm = sourceFile("src/main/kotlin/ee/nano/ui/forecast/OieForecastViewModel.kt").readText()
        assertTrue(forecastVm.contains("followCity(OieForecastLocation.fromStation(station))"))
        assertTrue(forecast.contains("onSelectedStationChanged = { onEvent(ForecastEvent.StationSelected(it)) }"))
        assertTrue(forecast.contains("is ForecastEvent.StationSelected -> selection.selectStation(event.station)"))
    }

    @Test
    fun `latest measured date propagation is station scoped`() {
        val appShell = sourceFile("src/main/kotlin/ee/nano/ui/navigation/AppShell.kt").readText()
        val oieVm = sourceFile("src/main/kotlin/ee/nano/ui/oie/OieViewModel.kt").readText()
        val forecastVm = sourceFile("src/main/kotlin/ee/nano/ui/forecast/OieForecastViewModel.kt").readText()
        val useCase = sourceFile("src/main/kotlin/ee/nano/domain/usecase/UpdateMeasuredDateUseCase.kt").readText()

        assertTrue(oieVm.contains("val station: OieStation"))
        assertFalse(oieVm.contains("OieForecastLocation.fromStation(station)"))
        assertFalse(appShell.contains("setLastMeasuredDate"))
        assertTrue(oieVm.contains("updateMeasuredDate.setLastMeasuredDate(state.lastMeasuredDate, state.station)"))
        val syncVm = sourceFile("src/main/kotlin/ee/nano/sync/SyncViewModel.kt").readText()
        assertTrue(syncVm.contains("updateMeasuredDate.setLastMeasuredDate(loadMeasured.latestMeasuredDay(preset, station), station)"))
        assertTrue(oieVm.contains("loadMeasured.latestMeasuredDay(preset, station, refresh)"))
        assertTrue(forecastVm.contains("setLastMeasuredDate(date, station)"))
        assertTrue(useCase.contains("accepted = current.station == station"))
    }

    @Test
    fun `compact landscape date picker uses input mode and date ranges normalize`() {
        val datePicker = sourceFile("src/main/kotlin/ee/nano/ui/common/DatePickerUtils.kt").readText()
        val dateRange = sourceFile("src/main/kotlin/ee/nano/domain/model/DateRange.kt").readText()
        val oieVm = sourceFile("src/main/kotlin/ee/nano/ui/oie/OieViewModel.kt").readText()
        val analysisVm = sourceFile("src/main/kotlin/ee/nano/ui/analysis/AnalysisDataViewModel.kt").readText()

        assertTrue(datePicker.contains("if (compactHeight) DisplayMode.Input else DisplayMode.Picker"))
        assertTrue(dateRange.contains("fun normalized()"))
        assertTrue(oieVm.contains("DateRange.of(start, end)"))
        assertTrue(analysisVm.contains("DateRange.of(start, end)"))
    }

    @Test
    fun `forecast date controls start after measured data and cap the model horizon`() {
        val datePicker = sourceFile("src/main/kotlin/ee/nano/ui/common/DatePickerUtils.kt").readText()
        val sharedControls = sourceFile("src/main/kotlin/ee/nano/ui/common/SharedContextExpandedControls.kt").readText()
        val syncVm = sourceFile("src/main/kotlin/ee/nano/sync/SyncViewModel.kt").readText()
        val useCase = sourceFile("src/main/kotlin/ee/nano/domain/usecase/UpdateMeasuredDateUseCase.kt").readText()

        assertTrue(datePicker.contains("minSelectableIso"))
        assertTrue(datePicker.contains("SelectableDates"))
        assertTrue(sharedControls.contains("minSelectableIso = if (usesForecastDates)"))
        assertTrue(sharedControls.contains("selectedContext.lastMeasuredDate?.let { DateUtils.nextDay(it) } ?: DateUtils.today()"))
        assertTrue(syncVm.contains("fun setForecastDateRange(start: String, end: String)"))
        assertTrue(useCase.contains("val minDate = current.lastMeasuredDate?.let { DateUtils.nextDay(it) } ?: today"))
        assertTrue(useCase.contains("val safeStart = if (start < minDate) minDate else start"))
        assertTrue(useCase.contains("FORECAST_HORIZON_DAYS"))
        assertTrue(useCase.contains("DateUtils.addDays(safeStart, FORECAST_HORIZON_DAYS - 1)"))
    }

    private fun sourceFile(relativePath: String): File = repoFile("oie/$relativePath")

    private companion object {
        val SYNC_VIEW_MODEL_USE = Regex("""import ee\.nano\.sync\.SyncViewModel|:\s*SyncViewModel\b|<SyncViewModel>|\bee\.nano\.sync\.SyncViewModel\b|\bSyncViewModel\s*\(""")
    }
}
