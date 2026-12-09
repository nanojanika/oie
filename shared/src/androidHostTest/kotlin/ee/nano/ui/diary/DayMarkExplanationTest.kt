package ee.nano.ui.diary

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class DayMarkExplanationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `the hint under the calendar says what a tap does and that the mark covers the day`() {
        assertEquals(
            "Puuduta päeva, kui sel päeval oli nähte. Märge kehtib terve päeva kohta.",
            AppStrings.get("symmark.wellbeing_hint", AppLanguage.ET)
        )
    }

    @Test
    fun `the info button next to the legend item explains the day mark and closes`() {
        val lang = AppLanguage.ET
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme { SymptomCalendarLegend() }
            }
        }

        composeRule.onNodeWithContentDescription(AppStrings.get("symmark.info_button", lang))
            .assertHasClickAction()
            .performClick()

        composeRule.onNodeWithText("Mis on päevamärge?").assertExists()
        composeRule.onNodeWithText(AppStrings.get("symmark.info_body", lang)).assertExists()
        composeRule.onNodeWithText(
            "Päevamärge näitab, et sel päeval oli nähte, näiteks aevastamist või sügelevaid silmi.",
            substring = true
        ).assertExists()

        composeRule.onNodeWithTag(DAY_MARK_INFO_CLOSE_TAG).performClick()
        composeRule.onNodeWithText("Mis on päevamärge?").assertDoesNotExist()
    }
}
