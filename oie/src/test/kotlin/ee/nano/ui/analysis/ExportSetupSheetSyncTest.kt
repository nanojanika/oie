package ee.nano.ui.analysis

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExportSetupSheetSyncTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.EN
    private val ready = mutableStateOf(false)

    private fun showSheet() = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides lang) {
            MaterialTheme {
                ExportSetupSheet(
                    uiState = AnalysisDataUiState(startDate = "2026-06-01", endDate = "2026-06-07"),
                    people = listOf(ExportPersonOption(EXPORT_SELF_KEY, "Ann", isActive = true)),
                    selectedKeys = setOf(EXPORT_SELF_KEY),
                    selectedNames = listOf("Ann"),
                    exportReady = ready.value,
                    onTogglePerson = {},
                    onDismiss = {},
                    onSave = {},
                    onShare = {}
                )
            }
        }
    }

    private fun save() = composeRule.onNodeWithContentDescription(AppStrings.get("analysis.export_save_cd", lang), useUnmergedTree = true)
    private fun share() = composeRule.onNodeWithContentDescription(AppStrings.get("analysis.export_share_cd", lang), useUnmergedTree = true)
    private val note get() = AppStrings.get("analysis.export_still_syncing", lang)

    @Test
    fun `while syncing Save and Share are disabled with the note, and they enable once synced`() {
        showSheet()
        composeRule.onNodeWithText(note).assertExists()
        save().assertIsNotEnabled()
        share().assertIsNotEnabled()

        ready.value = true
        composeRule.waitForIdle()

        composeRule.onNodeWithText(note).assertDoesNotExist()
        save().assertIsEnabled()
        share().assertIsEnabled()
    }

    @Test
    fun `export keys drop a person no longer offered and fall back to the active one`() {
        val people = listOf(
            ExportPersonOption(EXPORT_SELF_KEY, "Ann", isActive = true),
            ExportPersonOption("child:kid", "Kid", isActive = false)
        )
        assertEquals(listOf("child:kid", EXPORT_SELF_KEY), exportKeysToUse(linkedSetOf("child:kid", "child:gone", EXPORT_SELF_KEY), people, EXPORT_SELF_KEY).toList())
        assertEquals(setOf(EXPORT_SELF_KEY), exportKeysToUse(setOf("dependent:gone"), people, EXPORT_SELF_KEY))
    }
}
