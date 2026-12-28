package ee.nano.ui.diary

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.MIN_TOUCH_TARGET
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.PollenPreviewTheme
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.datetime.DatePeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class CalendarDayTouchTargetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val tab = mutableStateOf(DiarySubTab.SYMPTOM)
    private val taps = mutableListOf<String>()

    private fun show(fontScale: Float = 1f) {
        val actions = previewCalendarActions.copy(
            onDayTap = { taps += it },
            onDayMedicationsTap = { taps += it },
            onToggleSymptomMark = { date, _, _ -> taps += date },
            onSymptomDayTap = { date, _ -> taps += date }
        )
        composeRule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = fontScale)) {
                PollenPreviewTheme {
                    ProvideAppWindow {
                        CalendarSectionView(
                            state = CalendarSectionState(
                                calendarState = octoberReady,
                                activeSubTab = tab.value,
                                activeProfile = UserProfile(nickname = "Mari"),
                                activeTargetName = "Mari",
                                currentDay = TODAY
                            ),
                            actions = actions
                        )
                    }
                }
            }
        }
    }

    private fun prefixOf(tab: DiarySubTab) = when (tab) {
        DiarySubTab.SYMPTOM -> "symptom-day-"
        DiarySubTab.ALLERGY -> "allergy-day-"
        DiarySubTab.MEDICATION -> "medication-day-"
    }

    private fun days(prefix: String): List<SemanticsNode> =
        composeRule.onAllNodes(
            SemanticsMatcher("test tag starts with $prefix") {
                it.config.getOrNull(SemanticsProperties.TestTag)?.let { tag -> tag.startsWith(prefix) && tag.length > prefix.length } == true
            }
        ).fetchSemanticsNodes()

    private fun assertDaysAreTargets(where: String, fontScale: Float = 1f) {
        show(fontScale)
        val minPx = with(composeRule.density) { MIN_TOUCH_TARGET.toPx() } - 0.5f
        DiarySubTab.entries.forEach { shown ->
            composeRule.runOnIdle { tab.value = shown }
            composeRule.waitForIdle()
            val prefix = prefixOf(shown)
            val nodes = days(prefix)
            assertTrue("$where, $shown: no day is shown", nodes.isNotEmpty())
            val small = nodes.filter { it.size.width < minPx || it.size.height < minPx }.map { node ->
                val dp = with(composeRule.density) { "${node.size.width.toDp()} × ${node.size.height.toDp()}" }
                "${node.config[SemanticsProperties.TestTag].removePrefix(prefix)} $dp"
            }
            assertTrue("$where, $shown: days below 48 × 48 dp: $small", small.isEmpty())
            assertNoOverlapAndNoGap(where, shown, nodes)
        }
    }

    private fun assertNoOverlapAndNoGap(where: String, shown: DiarySubTab, nodes: List<SemanticsNode>) {
        val rows = nodes.groupBy { it.positionInRoot.y.toInt() }.values.map { row -> row.sortedBy { it.positionInRoot.x } }
        rows.forEach { row ->
            row.zipWithNext().forEach { (a, b) ->
                val aRight = a.positionInRoot.x + a.size.width
                assertTrue("$where, $shown: days overlap (${a.config[SemanticsProperties.TestTag]})", aRight <= b.positionInRoot.x + 0.5f)
            }
        }
        val row = rows.sortedBy { it.first().positionInRoot.y }.firstOrNull { it.size >= 2 } ?: return
        val (a, b) = row[0] to row[1]
        val x = (a.positionInRoot.x + a.size.width + b.positionInRoot.x) / 2f
        val y = a.positionInRoot.y + a.size.height / 2f
        taps.clear()
        composeRule.onRoot().performTouchInput { click(Offset(x, y)) }
        composeRule.waitForIdle()
        assertEquals("$where, $shown: a tap between two days reached no day", 1, taps.size)

        val below = nodes.filter { it.positionInRoot.y > a.positionInRoot.y + 1f }
            .minByOrNull { kotlin.math.abs(it.positionInRoot.x - a.positionInRoot.x) * 10_000 + it.positionInRoot.y } ?: return
        if (kotlin.math.abs(below.positionInRoot.x - a.positionInRoot.x) > 1f) return
        val yBetween = (a.positionInRoot.y + a.size.height + below.positionInRoot.y) / 2f
        taps.clear()
        composeRule.onRoot().performTouchInput { click(Offset(a.positionInRoot.x + a.size.width / 2f, yBetween)) }
        composeRule.waitForIdle()
        assertEquals(
            "$where, $shown: a tap between two rows reached no day (${a.config[SemanticsProperties.TestTag]} ${a.positionInRoot} ${a.size}, ${below.config[SemanticsProperties.TestTag]} ${below.positionInRoot}, y $yBetween, root ${composeRule.onRoot().fetchSemanticsNode().size})",
            1,
            taps.size
        )
        val gap = below.positionInRoot.y - (a.positionInRoot.y + a.size.height)
        assertTrue("$where, $shown: rows ${gap}px apart", gap <= 0.5f)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun `phone portrait at the default display size`() = assertDaysAreTargets("411 dp")

    @Test
    @Config(qualifiers = "w309dp-h686dp-port")
    fun `phone portrait at the largest display size`() = assertDaysAreTargets("309 dp")

    @Test
    @Config(qualifiers = "w360dp-h640dp-port")
    fun `a small phone in portrait`() = assertDaysAreTargets("360 dp")

    @Test
    @Config(qualifiers = "w360dp-h640dp-port")
    fun `a small phone at font scale 2`() = assertDaysAreTargets("360 dp, font 2.0", fontScale = 2f)

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port")
    fun `a tablet in portrait`() = assertDaysAreTargets("800 dp tablet")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun `a tablet in landscape`() = assertDaysAreTargets("1280 dp tablet")

    @Test
    @Config(qualifiers = "w1024dp-h1366dp-port")
    fun `the iPad in portrait`() = assertDaysAreTargets("1024 dp iPad")

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun `a short window`() = assertDaysAreTargets("640 × 360 dp")

    private companion object {
        const val TODAY = "2026-10-25"

        val octoberReady: CalendarUiState.Ready by lazy {
            val first = LocalDate(2026, 10, 1)
            val lead = first.dayOfWeek.ordinal - DayOfWeek.MONDAY.ordinal
            val month = (0 until 31).map { i ->
                val date = first.plus(DatePeriod(days = i))
                CalendarDay(
                    dateStr = date.toString(),
                    dayNum = i + 1,
                    pollenMaxSeverity = if (i % 3 == 0) PollenSeverity.MODERATE else PollenSeverity.NONE,
                    isToday = date.toString() == TODAY
                )
            }
            val days = List(lead) { CalendarDay(isPadding = true) } + month
            val padded = days + List((7 - days.size % 7) % 7) { CalendarDay(isPadding = true) }
            CalendarUiState.Ready(year = 2026, month = 10, monthLabel = "Oktoober 2026", days = padded)
        }
    }
}
