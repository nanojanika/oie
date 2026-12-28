package ee.nano.ui.common

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "en-rUS-land")
class OietolmPeriodControlsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var originalLocale: Locale

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
    }

    private val today = "2026-10-16"

    private val context = SelectedAppContext(
        dateRangePreset = DateRangePreset.DAYS_7,
        dateRange = DateRange("2026-10-10", today),
        lastMeasuredDate = "2026-10-12"
    )

    private val changes = mutableListOf<Triple<String, String, Boolean>>()

    private fun show(shownPeriod: ShownPeriod?, selectedContext: SelectedAppContext = context) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    SharedContextExpandedControls(
                        selectedContext = selectedContext,
                        profile = UserProfile(),
                        linkedChildren = emptyList(),
                        dependents = emptyList(),
                        onPersonTargetChanged = {},
                        onDateRangePresetChanged = {},
                        onSharedDateRangeChanged = { s, e, u -> changes += Triple(s, e, u) },
                        onSelectedStationChanged = {},
                        showPlace = false,
                        showPerson = false,
                        shownPeriod = shownPeriod
                    )
                }
            }
        }
    }

    private fun showOietolm() = show(ShownPeriod(DateRange("2026-10-06", "2026-10-12"), today))

    private fun shown(text: String) = composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun described(text: String) =
        composeRule.onAllNodes(hasContentDescription(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun okButton() = composeRule.onNode(hasText(AppStrings.get("datepicker.ok", AppLanguage.ET)) and hasClickAction())

    private fun type(digits: String) {
        composeRule.onNode(hasSetTextAction()).performTextReplacement(digits)
        composeRule.waitForIdle()
    }

    @Test
    fun `the chips show the period Oietolm shows`() {
        showOietolm()

        assertTrue(shown(DateUtils.isoToShortDisplay("2026-10-06")))
        assertTrue(shown(DateUtils.isoToShortDisplay("2026-10-12")))
        assertFalse(shown(DateUtils.isoToShortDisplay("2026-10-16")))
    }

    @Test
    fun `editing the start keeps the shown end`() {
        showOietolm()
        composeRule.onNodeWithText(DateUtils.isoToShortDisplay("2026-10-06")).performClick()
        type("01102026")
        okButton().performClick()

        assertEquals(listOf(Triple("2026-10-01", "2026-10-12", true)), changes)
    }

    @Test
    fun `editing the end keeps the shown start`() {
        showOietolm()
        composeRule.onNodeWithText(DateUtils.isoToShortDisplay("2026-10-12")).performClick()
        type("14102026")
        okButton().performClick()

        assertEquals(listOf(Triple("2026-10-06", "2026-10-14", true)), changes)
    }

    @Test
    fun `the start picker refuses a day after today or after the shown end and accepts the shown end`() {
        showOietolm()
        composeRule.onNodeWithText(DateUtils.isoToShortDisplay("2026-10-06")).performClick()
        type("17102026")
        okButton().assertIsNotEnabled()
        type("13102026")
        okButton().assertIsNotEnabled()
        type("12102026")
        okButton().assertIsEnabled()
    }

    @Test
    fun `the end picker refuses a day after today or before the shown start and accepts today`() {
        showOietolm()
        composeRule.onNodeWithText(DateUtils.isoToShortDisplay("2026-10-12")).performClick()
        type("17102026")
        okButton().assertIsNotEnabled()
        type("05102026")
        okButton().assertIsNotEnabled()
        type("16102026")
        okButton().assertIsEnabled()
    }

    private fun tapDay(text: String) {
        composeRule.onNode(hasContentDescription(", $text", substring = true) and hasClickAction() and !hasSetTextAction()).performClick()
        composeRule.waitForIdle()
    }

    private fun pickerOpen() = shown(AppStrings.get("datepicker.cancel", AppLanguage.ET))

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun `a start day tapped in the calendar applies at once and keeps the shown end`() {
        showOietolm()
        composeRule.onNodeWithText(DateUtils.isoToShortDisplay("2026-10-06")).performClick()
        assertFalse(shown(AppStrings.get("datepicker.ok", AppLanguage.ET)))
        composeRule.onNode(hasContentDescription(", 13. oktoober 2026", substring = true) and hasClickAction()).assertIsNotEnabled()

        tapDay("1. oktoober 2026")

        assertEquals(listOf(Triple("2026-10-01", "2026-10-12", true)), changes)
        assertFalse(pickerOpen())
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port")
    fun `an end day tapped in the calendar applies at once and days after today cannot be tapped`() {
        showOietolm()
        composeRule.onNodeWithText(DateUtils.isoToShortDisplay("2026-10-12")).performClick()
        composeRule.onNode(hasContentDescription(", 17. oktoober 2026", substring = true) and hasClickAction()).assertIsNotEnabled()
        composeRule.onNode(hasContentDescription(", 5. oktoober 2026", substring = true) and hasClickAction()).assertIsNotEnabled()

        tapDay("14. oktoober 2026")

        assertEquals(listOf(Triple("2026-10-06", "2026-10-14", true)), changes)
        assertFalse(pickerOpen())
    }

    @Test
    fun `editing the start of a range shown clamped keeps its stored end`() {
        val stored = SelectedAppContext(useCustomRange = true, dateRange = DateRange("2026-10-01", "2026-10-20"))
        show(ShownPeriod(DateRange("2026-10-01", today), today), selectedContext = stored)
        composeRule.onNodeWithText(DateUtils.isoToShortDisplay("2026-10-01")).performClick()
        type("03102026")
        okButton().performClick()

        assertEquals(listOf(Triple("2026-10-03", "2026-10-20", true)), changes)
    }

    @Test
    fun `the compact period chip names a custom range as shown, not past today`() {
        val custom = SelectedAppContext(useCustomRange = true, dateRange = DateRange("2026-10-01", "2026-10-20"))
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    CompactSharedContextSummary(
                        selectedContext = custom,
                        expanded = false,
                        onToggleExpanded = {},
                        showPlace = false,
                        showPerson = false,
                        shownPeriod = ShownPeriod(DateRange("2026-10-01", today), today)
                    )
                }
            }
        }

        assertTrue(described("${DateUtils.isoToShortDisplay("2026-10-01")}-${DateUtils.isoToShortDisplay(today)}"))
        assertFalse(described("${DateUtils.isoToShortDisplay("2026-10-01")}-${DateUtils.isoToShortDisplay("2026-10-20")}"))
    }

    @Test
    fun `Analuus shows its own range and its pickers accept future days`() {
        show(shownPeriod = null)

        assertTrue(shown(DateUtils.isoToShortDisplay("2026-10-10")))
        assertTrue(shown(DateUtils.isoToShortDisplay(today)))
        composeRule.onNodeWithText(DateUtils.isoToShortDisplay(today)).performClick()
        type("20102026")
        okButton().assertIsEnabled().performClick()

        assertEquals(listOf(Triple("2026-10-10", "2026-10-20", true)), changes)
    }
}
