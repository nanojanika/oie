package ee.nano.ui.analysis

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import ee.nano.domain.analysis.CorrelationResult
import ee.nano.domain.analysis.CorrelationStrength
import ee.nano.domain.analysis.OverlapFilter
import ee.nano.domain.analysis.PollenValueSummary
import ee.nano.domain.analysis.SymptomPollenSummary
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.ComparisonEvidence
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.DayDoses
import ee.nano.domain.model.DoseGroup
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.domain.model.FilterGap
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.MedicationChoice
import ee.nano.domain.model.MedicationCohort
import ee.nano.domain.model.MedicationCohortStats
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.PollenComparison
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.ShownDay
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.analysis.components.TIMELINE_OTHER_MEDICINE_LEGEND_TAG
import ee.nano.ui.analysis.components.TIMELINE_OTHER_MEDICINE_TAG
import ee.nano.ui.analysis.components.dayComparedText
import ee.nano.ui.analysis.components.timelineAccessibilityLabel
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp")
class OverlapFiltersScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nose = SymptomRecord(id = NOSE, nameEt = "Nohu", icon = "🤧")
    private val cough = SymptomRecord(id = COUGH, nameEt = "Köha", icon = "😷")
    private val courses = listOf(course("Desloratadiin", DESLORATADINE), course("Avamys", AVAMYS), course("Zyrtec", ZYRTEC))
    private val events = mutableListOf<AnalysisEvent>()

    private fun course(name: String, id: Long) = MedicationPeriodDisplay(
        medicationName = name,
        category = MedicationCategory.ANTIHISTAMINE,
        startDate = "2026-05-01",
        endDate = "2026-05-20",
        status = MedicationStatus.COMPLETED,
        isCustom = false,
        courseId = id
    )

    private fun state(
        filter: OverlapFilter = OverlapFilter(),
        gaps: List<FilterGap> = emptyList(),
        correlation: CorrelationUiState = CorrelationUiState.Ready(result(filter), emptySet(), 0),
        timeline: List<DailyEffectiveness> = days()
    ) = AnalysisScreenState(
        data = AnalysisDataUiState(startDate = "2026-05-01", endDate = "2026-05-20", selectedIndicatorIds = filter.indicatorIds),
        selectedContext = SelectedAppContext(monitoredSymptomIds = filter.symptomIds),
        allSymptoms = listOf(nose, cough),
        medicationChoice = MedicationChoice(courses, filter.courseIds),
        correlation = correlation,
        timeline = TimelineScreenState(
            EffectivenessTimelineUiState.Success(EffectivenessAnalysis(timeline, listOf(birchComparison()), filter = filter, filterGaps = gaps))
        )
    )

    private fun result(filter: OverlapFilter) = CorrelationResult(
        markedDayCorrelations = emptyList(),
        allergyImpacts = emptyList(),
        dominantTriggers = emptyList(),
        dominantStrength = CorrelationStrength.NONE,
        symptomFrequency = emptyList(),
        allergenFrequency = emptyList(),
        timeOfDayPattern = emptyMap(),
        totalEntries = 17,
        totalSymptomDays = 17,
        totalDays = 20,
        allergySymptomPollenValues = listOf(
            SymptomPollenSummary(nose, listOf(PollenValueSummary(PollenIndicator.BIRCH, 20f, 17, 5, 9, 38, otherMedicineCount = 3)), 17, 5, 9, 3)
        ),
        filter = filter
    )

    private fun birchComparison() = PollenComparison(
        PollenIndicator.BIRCH,
        ComparisonEvidence.Comparable(stats(MedicationCohort.MEDICATION, 5, 14), stats(MedicationCohort.NON_MEDICATION, 9, 17)),
        leftOutDays = 7,
        alsoOtherMedicineDays = 1
    )

    private fun stats(cohort: MedicationCohort, symptomDays: Int, exposed: Int) = MedicationCohortStats(
        cohort,
        symptomDays,
        exposed,
        symptomDays.toFloat() / exposed,
        (1..exposed).map { "2026-05-${it.toString().padStart(2, '0')}" }.toSet(),
        (1..symptomDays).map { "2026-05-${it.toString().padStart(2, '0')}" }.toSet()
    )

    private fun days() = listOf(day("2026-05-19", DoseGroup.CHOSEN), day("2026-05-20", DoseGroup.OTHER_ONLY))

    private fun day(date: String, group: DoseGroup) = DailyEffectiveness(
        date = date,
        dominantPollen = PollenIndicator.BIRCH,
        pollenSeverity = PollenSeverity.LOW,
        hasSymptoms = true,
        symptoms = listOf(cough),
        isMedicationDay = group != DoseGroup.NONE,
        medications = emptyList(),
        shown = ShownDay(PollenIndicator.BIRCH, PollenSeverity.LOW, hasSymptoms = false, hasDayMark = false, doses = DayDoses(group))
    )

    private fun render(state: AnalysisScreenState, lang: AppLanguage = AppLanguage.ET) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme { AnalysisScreen(state = state) { events += it } }
            }
        }
        composeRule.waitForIdle()
    }

    private fun scrollTo(text: String) = composeRule.onNodeWithTag(LIST).performScrollToNode(hasText(text, substring = true))

    @Test
    fun `with Kõik everywhere the choosers are there and no filter line`() {
        render(state())

        composeRule.onNodeWithTag(OVERLAP_FILTER_CHIPS_TAG).assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag(OVERLAP_FILTER_ACTIVE_TAG).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag(OVERLAP_FILTER_GAP_TAG).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `the filter line names every choice, stays when the content scrolls and clears all three`() {
        render(state(CHOSEN))
        val line = "Filtreeritud: Nohu · Desloratadiin · Kask"
        composeRule.onNodeWithText(line).assertIsDisplayed()

        val _ = composeRule.onNodeWithTag(LIST).performScrollToNode(hasTestTag(TIMELINE_OTHER_MEDICINE_LEGEND_TAG))
        composeRule.onNodeWithText(line).assertIsDisplayed()
        composeRule.onNodeWithTag(OVERLAP_FILTER_CHIPS_TAG).assertIsDisplayed()

        composeRule.onNodeWithText("Tühjenda filtrid").performClick()
        assertEquals(AnalysisEvent.OverlapFiltersCleared, events.last())
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun `in a low window the choosers scroll away and the filter line stays`() {
        render(state(CHOSEN))
        composeRule.onNodeWithTag(OVERLAP_FILTER_CHIPS_TAG).assertExists()

        val _ = composeRule.onNodeWithTag(LIST).performScrollToNode(hasTestTag(TIMELINE_OTHER_MEDICINE_LEGEND_TAG))

        composeRule.onNodeWithTag(OVERLAP_FILTER_ACTIVE_TAG).assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag(OVERLAP_FILTER_CHIPS_TAG).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `with a large font the whole filter line is readable, the choosers scroll away and clearing is an icon`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET, LocalDensity provides Density(1f, fontScale = 2f)) {
                MaterialTheme { AnalysisScreen(state = state(CHOSEN)) { events += it } }
            }
        }
        val _ = composeRule.onNodeWithTag(LIST).performScrollToNode(hasTestTag(TIMELINE_OTHER_MEDICINE_LEGEND_TAG))

        assertTrue(composeRule.onAllNodesWithTag(OVERLAP_FILTER_CHIPS_TAG).fetchSemanticsNodes().isEmpty())
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(
            "Filtreeritud: Nohu · Desloratadiin · Kask"
        ).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { val _ = it(layouts) }
        assertFalse(layouts.single().hasVisualOverflow)
        composeRule.onNodeWithContentDescription("Tühjenda filtrid").performClick()
        assertEquals(AnalysisEvent.OverlapFiltersCleared, events.last())
    }

    @Test
    fun `the choosers stay when the pollen source fails`() {
        render(state(CHOSEN, correlation = CorrelationUiState.Error(sourceServerFailure = true)))

        composeRule.onNodeWithTag(OVERLAP_FILTER_CHIPS_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(OVERLAP_FILTER_ACTIVE_TAG).assertIsDisplayed()
    }

    @Test
    fun `the top card shows days with only another medicine, in the text and when spoken`() {
        render(state(CHOSEN))

        val _ = composeRule.onNodeWithTag(LIST).performScrollToNode(hasContentDescription("muu ravim 3", substring = true))
        val spoken = composeRule.onAllNodes(hasContentDescription("muu ravim 3", substring = true), useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals("the symptom's own row and its birch value", 2, spoken.size)
    }

    @Test
    fun `the comparison is named after the chosen medicine and says which days it leaves out`() {
        render(state(CHOSEN))

        listOf(
            "Ravimipäev on päev, mil ravimikuur nägi ette annuse, mitte märgitud võtmine.",
            "Desloratadiin: 14 kokkupuutepäevast 5 päeval märgiti valitud sümptom",
            "Ravimita: 17 kokkupuutepäevast 9 päeval märgiti valitud sümptom",
            "Välja jäetud: 7 päeva, mil oli ette nähtud ainult teine ravim",
            "1 ravimipäeval oli ette nähtud ka teine ravim"
        ).forEach { val _ = scrollTo(it) }
        val _ = composeRule.onNode(hasContentDescription("Kask, Desloratadiin, 14", substring = true)).fetchSemanticsNode()
    }

    @Test
    fun `a day with only another medicine has the outlined mark, its legend and its own spoken text`() {
        render(state(CHOSEN))
        val _ = composeRule.onNodeWithTag(LIST).performScrollToNode(hasTestTag(TIMELINE_OTHER_MEDICINE_LEGEND_TAG))

        assertEquals(1, composeRule.onAllNodesWithTag("$TIMELINE_OTHER_MEDICINE_TAG-2026-05-20", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertTrue(composeRule.onAllNodesWithTag("$TIMELINE_OTHER_MEDICINE_TAG-2026-05-19", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        val spoken = timelineAccessibilityLabel(days().last(), AppLanguage.ET, null, CHOSEN)
        assertTrue(spoken, "Ette nähtud ainult teine ravim" in spoken)
        assertTrue(spoken, "Valitud sümptomit pole" in spoken)
    }

    @Test
    fun `a filter that finds nothing is named with a way back`() {
        render(state(OverlapFilter(symptomIds = setOf(NOSE)), gaps = listOf(FilterGap.SYMPTOM)))

        composeRule.onNodeWithText("Nohu: sel perioodil pole märgitud.").assertIsDisplayed()
        composeRule.onNodeWithText("Näita kõiki sümptomeid").performClick()
        assertEquals(AnalysisEvent.MonitoredSymptomsCleared, events.last())
    }

    @Test
    fun `the note about an empty filter is in sight when it appears on the open screen`() {
        var shown by mutableStateOf(state(CHOSEN))
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme { AnalysisScreen(state = shown) { events += it } }
            }
        }
        composeRule.waitForIdle()

        shown = state(CHOSEN.copy(indicatorIds = emptySet()), gaps = listOf(FilterGap.NO_INDICATOR_CHOSEN))
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Ühtegi indikaatorit pole valitud.").assertIsDisplayed()
    }

    @Test
    fun `several empty filters offer to clear them all`() {
        assertEquals(AnalysisEvent.OverlapFiltersCleared, filterGapAction(listOf(FilterGap.SYMPTOM, FilterGap.INDICATOR)).event)
        assertEquals(AnalysisEvent.EveryMedicationCourseShown, filterGapAction(listOf(FilterGap.MEDICINE)).event)
        assertEquals(AnalysisEvent.AllIndicatorsSelected, filterGapAction(listOf(FilterGap.NO_INDICATOR_CHOSEN)).event)
    }

    @Test
    fun `long choices are counted and Päevamärge is named`() {
        val filter = OverlapFilter(
            symptomIds = setOf(MARKED_DAY_SYMPTOM_ID, NOSE),
            courseIds = setOf(DESLORATADINE, AVAMYS, ZYRTEC),
            indicatorIds = setOf(PollenIndicator.BIRCH.id, PollenIndicator.GRASS.id, PollenIndicator.ALDER.id)
        )
        val text = activeFilterText(filter, overlapFilterNames(state(filter), AppLanguage.ET), AppLanguage.ET)
        assertEquals("Filtreeritud: Päevamärge, Nohu · Valitud ravimid · 3 indikaatorit", text)
        assertNull(activeFilterText(OverlapFilter(), OverlapFilterNames(), AppLanguage.ET))
    }

    @Test
    fun `the day sheet says how the day was compared, only while a medicine is chosen`() {
        val (chosen, other) = days()
        assertEquals("Võrdluses: ravimiga", dayComparedText(chosen, CHOSEN, AppLanguage.ET))
        assertEquals("Võrdlusest väljas: teine ravim", dayComparedText(other, CHOSEN, AppLanguage.ET))
        assertEquals("Võrdluses: ravimita", dayComparedText(day("2026-05-18", DoseGroup.NONE), CHOSEN, AppLanguage.ET))
        assertNull(dayComparedText(chosen, OverlapFilter(), AppLanguage.ET))
        assertNull(dayComparedText(chosen.copy(isPollenUnknown = true), CHOSEN, AppLanguage.ET))
        assertNull(
            "a day without the chosen pollen is not compared",
            dayComparedText(chosen.copy(shown = chosen.shown.copy(isCompared = false)), CHOSEN, AppLanguage.ET)
        )
    }

    @Test
    fun `a chosen symptom that no longer exists is no filter`() {
        val state = state(OverlapFilter(symptomIds = setOf(99L)))
        assertTrue(state.overlapFilter.everySymptom)
    }

    private companion object {
        const val NOSE = 1L
        const val COUGH = 2L
        const val DESLORATADINE = 21L
        const val AVAMYS = 22L
        const val ZYRTEC = 23L
        const val LIST = "recorded-patterns-ready-list"
        val CHOSEN = OverlapFilter(setOf(NOSE), setOf(DESLORATADINE), setOf(PollenIndicator.BIRCH.id))
    }
}
