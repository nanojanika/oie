package ee.nano.ui.common

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToNode
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.PollenTrend
import ee.nano.domain.model.PollenDataPoint
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.PollenStats
import ee.nano.ui.pollen.PollenUiState
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.AnalysisViewMode
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationChoice
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.analysis.AnalysisDataContent
import ee.nano.ui.analysis.AnalysisDataUiState
import ee.nano.ui.analysis.AnalysisEvent
import ee.nano.ui.analysis.AnalysisScreenState
import ee.nano.ui.forecast.ForecastEvent
import ee.nano.ui.forecast.ForecastScreen
import ee.nano.ui.forecast.ForecastScreenState
import ee.nano.ui.forecast.PollenForecastUiState
import ee.nano.domain.enum.PollenForecastLocation
import ee.nano.ui.pollen.PollenEvent
import ee.nano.ui.pollen.PollenScreen
import ee.nano.ui.pollen.PollenScreenState
import ee.nano.ui.theme.PollenTheme
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w360dp-h740dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MedicationSelectorTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val zyrtec = course(1L, "Tsetirisiin (Zyrtec)", "2026-12-21", "2026-12-31")
    private val desloratadiin = course(2L, "Desloratadiin", "2026-12-15", null)
    private val both = listOf(zyrtec, desloratadiin)

    private fun course(id: Long, name: String, start: String, end: String?) = MedicationPeriodDisplay(
        medicationName = name,
        category = MedicationCategory.ANTIHISTAMINE,
        startDate = start,
        endDate = end,
        status = MedicationStatus.ACTIVE,
        isCustom = false,
        courseId = id
    )

    private fun show(fontScale: Float = 1f, lang: AppLanguage = AppLanguage.ET, content: @Composable () -> Unit) = composeRule.setContent {
        CompositionLocalProvider(
            LocalAppLanguage provides lang,
            LocalDensity provides Density(LocalDensity.current.density, fontScale)
        ) { PollenTheme { content() } }
    }

    private fun chip(choice: String) = composeRule.onNodeWithContentDescription("$CHIP$choice")

    private fun noChooser() = composeRule.onNode(hasContentDescription(CHIP, substring = true)).assertDoesNotExist()

    @Test
    fun `the menu ticks one, both or all courses and stays open while ticking`() {
        var chosen by mutableStateOf(emptySet<Long>())
        show {
            MedicationSelector(
                choice = MedicationChoice(both, chosen),
                onToggleCourse = { chosen = if (it in chosen) chosen - it else chosen + it },
                onShowEvery = { chosen = emptySet() }
            )
        }
        chip("Kõik").performClick()
        val zyrtecRow = composeRule.onNodeWithContentDescription("Tsetirisiin (Zyrtec), 21. detsember 2026 – 31. detsember 2026")
        val desloratadiinRow = composeRule.onNodeWithContentDescription("Desloratadiin, 15. detsember 2026")
        composeRule.onNodeWithText("Kõik").assertIsSelected()
        zyrtecRow.assertIsOff().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)).assertHeightIsAtLeast(48.dp)

        zyrtecRow.performClick()
        zyrtecRow.assertIsOn()
        desloratadiinRow.assertIsOff().performClick()
        assertEquals(setOf(1L, 2L), chosen)
        chip("2 valitud").assertExists()

        zyrtecRow.performClick()
        chip("Desloratadiin").assertExists()
        composeRule.onNodeWithText("Kõik").performClick()
        assertEquals(emptySet<Long>(), chosen)
        chip("Kõik").assertExists()
        desloratadiinRow.assertDoesNotExist()
    }

    @Test
    fun `an own medicine keeps the name as typed in English, also when a built-in one is translated`() {
        val own = zyrtec.copy(medicationName = "Kromoglitsiinhape", isCustom = true)
        val builtIn = desloratadiin.copy(medicationName = "Kromoglitsiinhape")
        show(lang = AppLanguage.EN) { MedicationSelector(MedicationChoice(listOf(own, builtIn), setOf(own.courseId)), onToggleCourse = {}, onShowEvery = {}) }

        composeRule.onNode(hasContentDescription(": Kromoglitsiinhape", substring = true)).performClick()
        composeRule.onNode(hasContentDescription("Kromoglitsiinhape, ", substring = true)).assertIsOn()
        composeRule.onNode(hasContentDescription("Cromoglicic acid, ", substring = true)).assertIsOff()
    }

    @Test
    fun `names and dates are whole in the menu at font scale 2 on a narrow phone`() {
        show(fontScale = 2f) { MedicationSelector(MedicationChoice(both), onToggleCourse = {}, onShowEvery = {}) }
        chip("Kõik").performClick()

        listOf("Tsetirisiin (Zyrtec)", "21.12.2026 – 31.12.2026", "15.12.2026 –").forEach { text ->
            val layouts = mutableListOf<TextLayoutResult>()
            val node = composeRule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            val layout = layouts.single()
            val widest = (0 until layout.lineCount).maxOf { layout.getLineRight(it) - layout.getLineLeft(it) }
            assertTrue("$text is cut: $widest px > ${layout.size.width} px", widest <= layout.size.width + 0.5f)
            assertFalse("$text is cut in height", layout.didOverflowHeight)
            assertEquals("$text loses characters", text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        }
    }

    @Test
    fun `Õietolm offers the chooser from two courses on and only with medicines on`() {
        val events = mutableListOf<PollenEvent>()
        checkScreen(tick = { assertEquals(PollenEvent.MedicationCourseToggled(1L), events.last()) }) { on, choice ->
            PollenScreen(PollenScreenState(headerExpanded = true, showMedications = on, medicationChoice = choice)) { events += it }
        }
    }

    @Test
    fun `Prognoos offers the chooser from two courses on and only with medicines on`() {
        val events = mutableListOf<ForecastEvent>()
        checkScreen(tick = { assertEquals(ForecastEvent.MedicationCourseToggled(1L), events.last()) }) { on, choice ->
            ForecastScreen(
                ForecastScreenState(
                    forecast = PollenForecastUiState.Unavailable(PollenForecastLocation.TALLINN),
                    headerExpanded = true,
                    showMedications = on,
                    medicationChoice = choice
                )
            ) { events += it }
        }
    }

    @Test
    fun `Analüüs offers the chooser from two courses on and only with medicines on`() {
        val events = mutableListOf<AnalysisEvent>()
        checkScreen(tick = { assertEquals(AnalysisEvent.MedicationCourseToggled(1L), events.last()) }) { on, choice ->
            AnalysisDataContent(
                state = AnalysisScreenState(
                    data = AnalysisDataUiState(startDate = "2026-12-01", endDate = "2026-12-24", showMedications = on),
                    headerExpanded = true,
                    medicationChoice = choice
                ),
                onEvent = { events += it },
                viewMode = AnalysisViewMode.TABLE
            )
        }
    }

    @Test
    fun `the charts and day cards of Õietolm name and mark only the chosen own medicine`() {
        val own = course(3L, "Vanaema tilgad", "2026-05-02", "2026-05-03").copy(isCustom = true)
        val builtIn = course(4L, "Desloratadiin", "2026-05-01", null)
        val measurements = (1..4).map { PollenMeasurement(measured = "2026-05-0$it 01:00:00", value = "${it * 20}", station = 23, indicator = 44) }
        val stats = PollenStats(
            indicatorId = 44,
            maxValue = 80f,
            avgValue = 50f,
            peakDate = "2026-05-04",
            totalReadings = 4,
            trend = PollenTrend.UP,
            dataPoints = (1..4).map { PollenDataPoint("2026-05-0$it", it * 20f) }
        )
        var choice by mutableStateOf(MedicationChoice(listOf(own, builtIn), setOf(own.courseId)))
        var tab by mutableStateOf(ActiveTab.CURRENT)
        show {
            PollenScreen(
                PollenScreenState(
                    pollen = PollenUiState.Success(measurements, mapOf(44 to stats), listOf(44), PollenStation.TALLINN, "2026-05-04"),
                    activeTab = tab,
                    showMedications = true,
                    medicationPeriods = choice.shown(listOf(own, builtIn)),
                    medicationChoice = choice
                )
            ) {}
        }
        fun chart(medicines: String) = hasContentDescription("ravimid: $medicines", substring = true)
        val list = composeRule.onNode(hasScrollToNodeAction())
        val _ = list.performScrollToNode(chart("Vanaema tilgad"))
        composeRule.onNode(hasContentDescription("Desloratadiin", substring = true)).assertDoesNotExist()

        choice = MedicationChoice(choice.courses)
        composeRule.waitForIdle()
        composeRule.onNode(
            hasContentDescription("Vanaema tilgad", substring = true) and hasContentDescription("Desloratadiin", substring = true)
        ).assertExists()

        choice = MedicationChoice(choice.courses, setOf(own.courseId))
        tab = ActiveTab.HISTORY
        composeRule.waitForIdle()
        val _ = composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("💊"))
        composeRule.onAllNodesWithText("💊").assertCountEquals(2)
    }

    private fun checkScreen(tick: () -> Unit, screen: @Composable (Boolean, MedicationChoice) -> Unit) {
        var on by mutableStateOf(true)
        var choice by mutableStateOf(MedicationChoice())
        show { screen(on, choice) }
        noChooser()
        choice = MedicationChoice(listOf(zyrtec))
        composeRule.waitForIdle()
        noChooser()
        choice = MedicationChoice(both)
        composeRule.waitForIdle()
        chip("Kõik").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Tsetirisiin (Zyrtec), 21. detsember 2026 – 31. detsember 2026").performClick()
        tick()
        on = false
        composeRule.waitForIdle()
        noChooser()
    }

    private companion object {
        const val CHIP = "Vali näidatavad ravimid: "
    }
}
