package ee.nano.ui.diary

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.toSize
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.diary.CalendarWeekViewTest.Companion.ready
import ee.nano.ui.theme.PollenPreviewTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class DiaryHeaderBoundsTest(private val qualifiers: String, private val fontScale: Float) {

    private val composeRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() {
            RuntimeEnvironment.setQualifiers(qualifiers)
            RuntimeEnvironment.setFontScale(fontScale)
        }
    }).around(composeRule)

    private data class CalendarBounds(val month: Rect, val visibleMonth: Rect, val lastWeek: Rect)

    @Test
    fun `an open person or location choice leaves the calendar and its last week in place`() {
        composeRule.setContent {
            PollenPreviewTheme {
                ProvideAppWindow {
                    CalendarSectionView(
                        state = CalendarSectionState(
                            calendarState = ready(2026, 11),
                            activeProfile = UserProfile(nickname = "Mari"),
                            activeTargetName = "Mari",
                            linkedChildren = listOf(LinkedChild(uid = "child", nickname = "Jüri", avatar = "🐻", colorIndex = 0)),
                            dependents = listOf(DependentPerson(id = "dependent", nickname = "Vanaisa", avatar = "👴", colorIndex = 0))
                        ),
                        actions = previewCalendarActions
                    )
                }
            }
        }
        val closed = calendarBounds()
        assertTrue("the last week has a size", closed.lastWeek.height > 0f)

        composeRule.onNode(hasContentDescription("Isik", substring = true)).performTouchInput { click(Offset(CHIP_EDGE_PX, centerY)) }
        composeRule.onNode(hasContentDescription("🐻 Jüri, seotud laps", substring = true)).assertExists("the choice is not open")

        assertEquals(closed, calendarBounds())
    }

    private fun calendarBounds(): CalendarBounds {
        val month = composeRule.onNodeWithTag(CALENDAR_MONTH_VIEW_TAG).fetchSemanticsNode()
        val lastDay = composeRule.onNodeWithTag("symptom-day-2026-11-30").fetchSemanticsNode()
        return CalendarBounds(
            month = Rect(month.positionInRoot, month.size.toSize()),
            visibleMonth = month.boundsInRoot,
            lastWeek = Rect(lastDay.positionInRoot, lastDay.size.toSize())
        )
    }

    companion object {
        private const val CHIP_EDGE_PX = 12f

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} font {1}")
        fun screens(): List<Array<Any>> =
            listOf("w360dp-h640dp-port-mdpi", "w640dp-h360dp-land-mdpi", "w800dp-h1280dp-port-mdpi", "w1280dp-h800dp-land-mdpi")
                .flatMap { screen -> listOf(1.0f, 1.3f, 2.0f).map { font -> arrayOf<Any>(screen, font) } }
    }
}
