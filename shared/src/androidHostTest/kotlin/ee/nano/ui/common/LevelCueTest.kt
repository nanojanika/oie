package ee.nano.ui.common

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ee.nano.domain.analysis.PollenValueSummary
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.PollenForecastDay
import ee.nano.domain.model.PollenForecastSpecies
import ee.nano.domain.model.PollenMeasurement
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.analysis.AnalysisDataTable
import ee.nano.ui.analysis.AnalysisDataUiState
import ee.nano.ui.analysis.SymptomPollenValueSections
import ee.nano.ui.analysis.TABLE_SMALL_VALUE
import ee.nano.ui.analysis.tableCellValue
import ee.nano.ui.diary.CalendarDay
import ee.nano.ui.diary.CalendarLegend
import ee.nano.ui.diary.DayCell
import ee.nano.ui.diary.MedicationDayCell
import ee.nano.ui.diary.POLLEN_DOTS_TAG
import ee.nano.ui.diary.PollenDaySummary
import ee.nano.ui.diary.SymptomDayCell
import ee.nano.ui.forecast.ForecastDayValueCard
import ee.nano.ui.pollen.PollenHistoryView
import ee.nano.ui.pollen.SPECIES_CHIP_LEVEL_TAG
import ee.nano.ui.pollen.SPECIES_CHIP_VALUE_TAG
import ee.nano.ui.pollen.TOTAL_CHIP_LEVEL_TAG
import ee.nano.ui.pollen.spokenValue
import ee.nano.ui.theme.PollenTheme
import ee.nano.ui.theme.levelMark
import ee.nano.ui.theme.textColor
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LevelCueTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var scheme: ColorScheme

    @Test
    fun `the mark is one dot per level step and nothing for none`() {
        assertEquals(listOf("", "●", "●●", "●●●"), PollenSeverity.entries.map { it.levelMark() })
    }

    @Test
    fun `a diary sheet chip shows the level word on its tint and reads as one sentence`() {
        show(AppLanguage.ET) { PollenDaySummary(listOf(reading("120", PollenIndicator.BIRCH))) }

        composeRule.onNodeWithContentDescription("Kask 120, Kõrge").assertExists()
        composeRule.onNodeWithTag(SPECIES_CHIP_LEVEL_TAG, useUnmergedTree = true).assertTextEquals("Kõrge")
    }

    @Test
    fun `at font scale 2 a diary sheet chip keeps its value and level word whole`() {
        show(AppLanguage.ET, fontScale = 2f) {
            Box(Modifier.width(200.dp)) { PollenDaySummary(listOf(reading("245.3", PollenIndicator.ALDER))) }
        }

        assertWhole(SPECIES_CHIP_VALUE_TAG)
        assertWhole(SPECIES_CHIP_LEVEL_TAG)
    }

    @Test
    fun `the Oietolm sigma chip shows its level word beside the number`() {
        show(AppLanguage.ET) { PollenHistoryView(measurements = listOf(reading("35", PollenIndicator.GRASS))) }

        composeRule.onNodeWithContentDescription("Kokku 35, Mõõdukas").assertExists()
        composeRule.onNodeWithTag(TOTAL_CHIP_LEVEL_TAG, useUnmergedTree = true).assertTextEquals("Mõõdukas")
        composeRule.onNodeWithText("Σ 35", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `at font scale 2 the Prognoos sigma chip keeps its level word whole`() {
        show(AppLanguage.EN, fontScale = 2f) { ForecastDayValueCard(day = forecastDay(species("BIRCH", 120.0))) }

        composeRule.onNodeWithContentDescription("Total 120, High").assertExists()
        composeRule.onNodeWithTag(TOTAL_CHIP_LEVEL_TAG, useUnmergedTree = true).assertTextEquals("High")
        assertWhole(TOTAL_CHIP_LEVEL_TAG)
    }

    @Test
    fun `a Tabel species cell shows the mark in its level's text shade and reads the word`() {
        show(AppLanguage.ET) { AnalysisDataTable(tableState(), monitoredSymptomIds = emptySet(), allSymptoms = emptyList()) }

        val cell = composeRule.onNodeWithText("85 ●●", useUnmergedTree = true)
        cell.assertIsDisplayed()
        assertEquals("the mark is drawn in the text shade", PollenSeverity.MODERATE.textColor(scheme), textLayout(cell).layoutInput.style.color)
        composeRule.onNode(hasContentDescription("Kask 85, Mõõdukas")).assertExists()
    }

    @Test
    fun `a Tabel value above 0 that rounds to 0 shows and reads as under 1 with its mark, never as 0`() {
        show(AppLanguage.ET) { AnalysisDataTable(tableState(value = "0.3"), monitoredSymptomIds = emptySet(), allSymptoms = emptyList()) }

        val level = PollenSeverity.fromMeasured(0.3f, PollenIndicator.BIRCH)
        composeRule.onNodeWithText("<1 ${level.levelMark()}".trim(), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(hasContentDescription("Kask alla 1, ${level.label(AppLanguage.ET)}")).assertExists()
        assertEquals(0, composeRule.onAllNodesWithText("0 ${level.levelMark()}".trim(), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(listOf(null, null, "<1", "1", "85"), listOf(null, 0f, 0.3f, 0.5f, 85f).map { tableCellValue(it) })
    }

    @Test
    fun `a Tabel Kokku total above 0 that rounds to 0 shows as under 1, never as 0`() {
        val state = AnalysisDataUiState(
            measurements = listOf(
                PollenMeasurement(measured = "2026-05-15 00:00:00", value = "0.2", station = 23, indicator = PollenIndicator.ALDER.id),
                PollenMeasurement(measured = "2026-05-15 00:00:00", value = "0.2", station = 23, indicator = PollenIndicator.BIRCH.id)
            ),
            selectedIndicatorIds = setOf(PollenIndicator.ALDER.id, PollenIndicator.BIRCH.id),
            startDate = "2026-05-15",
            endDate = "2026-05-15",
            showMedications = false,
            showSumSeries = true
        )
        show(AppLanguage.ET) { AnalysisDataTable(state, monitoredSymptomIds = emptySet(), allSymptoms = emptyList()) }

        composeRule.onNode(hasContentDescription("Kokku alla 1"))
            .assertIsDisplayed()
            .assert(hasText(TABLE_SMALL_VALUE, substring = false))
        composeRule.onAllNodesWithText(TABLE_SMALL_VALUE, useUnmergedTree = true).assertCountEquals(1)
        assertEquals(listOf(null, null, null), listOf(Float.NaN, Float.POSITIVE_INFINITY, -0.3f).map { tableCellValue(it) })
    }

    @Test
    fun `a Tabel dash cell reads its column, a measured 0 as 0 and a day without a measurement as no data`() {
        show(AppLanguage.ET) { AnalysisDataTable(dashState(), monitoredSymptomIds = emptySet(), allSymptoms = emptyList()) }

        val none = PollenSeverity.NONE.label(AppLanguage.ET)
        composeRule.onNode(hasContentDescription("Kokku 0")).assert(hasText("–", substring = false))
        composeRule.onNode(hasContentDescription("Kask 0, $none")).assert(hasText("–", substring = false))
        composeRule.onNode(hasContentDescription("Kokku: andmed puuduvad")).assert(hasText("–", substring = false))
        composeRule.onNode(hasContentDescription("Kask: andmed puuduvad")).assert(hasText("–", substring = false))
    }

    @Test
    fun `in English a Tabel dash cell without a measurement reads no data and an under-1 total reads under 1`() {
        show(AppLanguage.EN) { AnalysisDataTable(dashState(birchOnFirstDay = "0.3"), monitoredSymptomIds = emptySet(), allSymptoms = emptyList()) }

        composeRule.onNode(hasContentDescription("Total under 1")).assert(hasText(TABLE_SMALL_VALUE, substring = false))
        composeRule.onNode(hasContentDescription("Total: no data")).assert(hasText("–", substring = false))
        composeRule.onNode(hasContentDescription("Birch: no data")).assert(hasText("–", substring = false))
    }

    private fun dashState(birchOnFirstDay: String = "0") = AnalysisDataUiState(
        measurements = listOf(PollenMeasurement(measured = "2026-05-15 00:00:00", value = birchOnFirstDay, station = 23, indicator = PollenIndicator.BIRCH.id)),
        selectedIndicatorIds = setOf(PollenIndicator.BIRCH.id),
        startDate = "2026-05-15",
        endDate = "2026-05-16",
        showMedications = false,
        showSumSeries = true
    )

    @Test
    fun `in English an under-1 cell reads under 1, and the spoken form is only for under 1`() {
        show(AppLanguage.EN) { AnalysisDataTable(tableState(value = "0.3"), monitoredSymptomIds = emptySet(), allSymptoms = emptyList()) }

        val level = PollenSeverity.fromMeasured(0.3f, PollenIndicator.BIRCH)
        composeRule.onNode(hasContentDescription("Birch under 1, ${level.label(AppLanguage.EN)}")).assertExists()
        assertEquals(listOf("under 1", "under 0.1", "85", "0.4"), listOf(TABLE_SMALL_VALUE, "<0.1", "85", "0.4").map { spokenValue(it, AppLanguage.EN) })
        assertEquals(listOf("alla 1", "alla 0,1", "0,4"), listOf(TABLE_SMALL_VALUE, "<0.1", "0.4").map { spokenValue(it, AppLanguage.ET) })
    }

    @Test
    fun `at font scale 2 a Tabel species cell shows its value and mark whole`() {
        show(AppLanguage.ET, fontScale = 2f) {
            AnalysisDataTable(tableState(value = "1234"), monitoredSymptomIds = emptySet(), allSymptoms = emptyList())
        }

        val text = "1234 ●●●"
        val layout = textLayout(composeRule.onNodeWithText(text, useUnmergedTree = true))
        assertTrue("the value or the mark is split over lines", layout.lineCount <= 2)
        assertTrue("the cell cuts its lines", !layout.didOverflowHeight)
        assertEquals("a line is cut short", text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        (0 until layout.lineCount).forEach { line ->
            assertTrue("line $line is wider than the cell", layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 0.5f)
        }
    }

    @Test
    fun `a symptom-day pollen value shows the mark and reads the level word`() {
        show(AppLanguage.ET) {
            SymptomPollenValueSections(
                markedDayPollenValues = listOf(PollenValueSummary(PollenIndicator.BIRCH, 120f, totalCount = 1, exposedCount = 1)),
                markedDayTotalCount = 1,
                markedDayMedicatedCount = 0,
                markedDayNonMedicatedCount = 1,
                allergySymptomPollenValues = emptyList()
            )
        }

        composeRule.onNodeWithText("●●●", substring = true, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(hasContentDescription("120 tk/m³, Kõrge (", substring = true)).assertExists()
    }

    @Test
    fun `Paevik calendar cells draw one to three dots per level, none for none, and read the level`() {
        val levels = PollenSeverity.entries
        show(AppLanguage.ET) {
            Row {
                levels.forEachIndexed { i, level ->
                    DayCell(day = day(i + 1, level), modifier = Modifier.width(48.dp).testTag("cell-$level"), onClick = {})
                }
            }
        }

        levels.forEach { level ->
            val dots = level.levelMark().length
            (1..3).forEach { n ->
                composeRule.onAllNodesWithTag("$POLLEN_DOTS_TAG-$n", useUnmergedTree = true)
                    .assertCountEquals(levels.count { it.levelMark().length == n })
            }
            pollenLevelLabel(level, AppLanguage.ET)?.let { word ->
                composeRule.onNodeWithTag("cell-$level").assert(hasContentDescription(word, substring = true))
            }
            if (dots == 0) composeRule.onNodeWithTag("cell-$level").assert(hasContentDescription("õietolm", substring = true).not())
        }
    }

    @Test
    fun `at font scale 2 in a small cell the three dots stay inside it and the cell keeps its size`() {
        show(AppLanguage.ET, fontScale = 2f) {
            Row {
                DayCell(day = day(1, PollenSeverity.HIGH), modifier = Modifier.width(40.dp).testTag("high"), onClick = {})
                DayCell(day = day(2, PollenSeverity.NONE), modifier = Modifier.width(40.dp).testTag("none"), onClick = {})
                MedicationDayCell(day = day(3, PollenSeverity.HIGH), modifier = Modifier.width(40.dp).testTag("med"), onClick = {})
                SymptomDayCell(
                    day = day(4, PollenSeverity.HIGH),
                    isMarked = false,
                    modifier = Modifier.width(40.dp).testTag("sym"),
                    onClick = {},
                    onLongClick = {}
                )
            }
        }

        val high = composeRule.onNodeWithTag("high").fetchSemanticsNode().boundsInRoot
        val none = composeRule.onNodeWithTag("none").fetchSemanticsNode().boundsInRoot
        assertEquals("the dots make the cell grow", none.height, high.height, 0.5f)
        val dots = composeRule.onAllNodesWithTag("$POLLEN_DOTS_TAG-3", useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals("Allergia, Ravim and Sümptomid cells each draw three dots", 3, dots.size)
        listOf("high", "med", "sym").zip(dots.sortedBy { it.boundsInRoot.left }).forEach { (tag, dot) ->
            val cell = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag: the dots leave the cell", dot.boundsInRoot.left >= cell.left - 0.5f && dot.boundsInRoot.right <= cell.right + 0.5f)
        }
    }

    @Test
    fun `the Paevik calendar legend shows each level's dots`() {
        show(AppLanguage.ET) { Column { CalendarLegend() } }

        (1..3).forEach { composeRule.onAllNodesWithTag("$POLLEN_DOTS_TAG-$it", useUnmergedTree = true).assertCountEquals(1) }
        listOf(PollenSeverity.LOW, PollenSeverity.MODERATE, PollenSeverity.HIGH).forEach {
            composeRule.onNodeWithText(pollenLevelLabel(it, AppLanguage.ET)!!, useUnmergedTree = true).assertIsDisplayed()
        }
    }

    private fun day(n: Int, level: PollenSeverity) =
        CalendarDay(dateStr = "2026-05-%02d".format(n), dayNum = n, pollenMaxSeverity = level)

    private fun assertWhole(tag: String) {
        val layout = textLayout(composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed())
        val needed = layout.multiParagraph.intrinsics.maxIntrinsicWidth
        assertEquals("$tag wrapped", 1, layout.lineCount)
        assertTrue("$tag is cut: ${layout.size.width} px < $needed px", layout.size.width >= needed - 0.5f)
    }

    private fun textLayout(node: SemanticsNodeInteraction): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        val _ = node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.single()
    }

    private fun show(lang: AppLanguage, fontScale: Float = 1f, content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalAppLanguage provides lang,
                LocalDensity provides Density(density.density, fontScale)
            ) {
                PollenTheme {
                    scheme = MaterialTheme.colorScheme
                    content()
                }
            }
        }
    }

    private fun tableState(value: String = "85") = AnalysisDataUiState(
        measurements = listOf(PollenMeasurement(measured = "2026-05-15 00:00:00", value = value, station = 23, indicator = PollenIndicator.BIRCH.id)),
        selectedIndicatorIds = setOf(PollenIndicator.BIRCH.id),
        startDate = "2026-05-15",
        endDate = "2026-05-15",
        showMedications = false,
        showSumSeries = false
    )

    private fun reading(value: String, indicator: PollenIndicator) =
        PollenMeasurement(measured = "2026-05-11 01:00:00", value = value, station = 23, indicator = indicator.id)

    private fun forecastDay(vararg species: PollenForecastSpecies) =
        PollenForecastDay(date = "2026-05-11", validFrom = null, validTo = null, species = species.toList())

    private fun species(key: String, value: Double): PollenForecastSpecies {
        val indicator = requireNotNull(PollenIndicator.fromSpeciesKey(key))
        return PollenForecastSpecies(
            speciesKey = key,
            labelEt = indicator.displayNameEt,
            labelEn = indicator.displayNameEn,
            value = value,
            unit = "grains/m3",
            trend = null,
            quality = null,
            isAvailable = true,
            disposition = null,
            visibility = "visible",
            forecastLabel = null
        )
    }
}
