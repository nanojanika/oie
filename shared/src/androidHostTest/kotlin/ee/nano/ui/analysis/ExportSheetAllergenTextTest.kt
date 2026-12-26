package ee.nano.ui.analysis

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExportSheetAllergenTextTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val ann = ExportPersonOption(EXPORT_SELF_KEY, "Ann", isActive = true)
    private val kid = ExportPersonOption("child:kid", "Kid", isActive = false, hasAllergens = true)
    private val selected = mutableStateOf(setOf(EXPORT_SELF_KEY))

    private fun assertGroupsFollowSelection(lang: AppLanguage, without: String, with: String) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    ExportSetupSheet(
                        uiState = AnalysisDataUiState(startDate = "2026-06-01", endDate = "2026-06-07"),
                        people = listOf(ann, kid),
                        selectedKeys = selected.value,
                        selectedNames = listOf("Ann"),
                        fileName = "f.csv",
                        onTogglePerson = {},
                        onDismiss = {},
                        onSave = {},
                        onShare = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText(without).assertExists()

        selected.value = setOf(EXPORT_SELF_KEY, "child:kid")
        composeRule.waitForIdle()

        composeRule.onNodeWithText(with).assertExists()
        composeRule.onNodeWithText(without).assertDoesNotExist()
    }

    @Test
    fun `the Estonian sheet names allergens only when a selected person has them`() = assertGroupsFollowSelection(
        AppLanguage.ET,
        without = "õietolm, sümptomid, ravimiperioodid, ravimi võtmise logid",
        with = "õietolm, sümptomid ja allergeenid, ravimiperioodid, ravimi võtmise logid"
    )

    @Test
    fun `the English sheet names allergens only when a selected person has them`() = assertGroupsFollowSelection(
        AppLanguage.EN,
        without = "pollen, symptoms, medication periods, medication taken logs",
        with = "pollen, symptoms and allergens, medication periods, medication taken logs"
    )

    @Test
    fun `a selection of people no longer offered is worded for the active person the export falls back to`() {
        val gone = setOf("child:gone")
        assertEquals("analysis.export_group_symptoms", exportHealthGroupKey(gone, listOf(ann, kid)))
        assertEquals("analysis.export_group_health", exportHealthGroupKey(gone, listOf(ann.copy(hasAllergens = true), kid)))
    }
}
