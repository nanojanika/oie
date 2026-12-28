package ee.nano.ui.pollen

import android.app.UiAutomation
import android.content.res.Configuration
import android.content.res.Resources
import android.os.SystemClock
import android.provider.Settings
import android.view.Surface
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SeverityThresholdsSheetTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun estonianSheetListsEverySpeciesWithItsRanges() = assertRows(AppLanguage.ET)

    @Test
    fun englishSheetListsEverySpeciesWithItsRanges() = assertRows(AppLanguage.EN)

    @Test
    fun backDismissesTheSheetThroughOnDismiss() {
        var dismissed = 0
        composeRule.setContent {
            var show by remember { mutableStateOf(true) }
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    if (show) {
                        SeverityThresholdsSheet(onDismiss = {
                            dismissed++
                            show = false
                        })
                    }
                }
            }
        }
        val title = AppStrings.get("severity.thresholds.title", AppLanguage.ET)
        composeRule.onNodeWithText(title).assertIsDisplayed()

        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        composeRule.waitForIdle()

        composeRule.onNodeWithText(title).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, dismissed) }
    }

    @Test
    fun atFontScale2InLandscapeTheLastRowScrollsIntoView() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val resolver = instrumentation.targetContext.contentResolver
        val autoRotate = Settings.System.getInt(resolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
        val userRotation = Settings.System.getInt(resolver, Settings.System.USER_ROTATION, Surface.ROTATION_0)
        val originalOrientation = activityOrientation()
        val originalFontScale = Configuration(composeRule.activity.resources.configuration).fontScale
        var scaled: Resources? = null
        val lang = AppLanguage.ET
        try {
            rotateToLandscape()
            assumeTrue("landscape is not reachable on this device", activityOrientation() == Configuration.ORIENTATION_LANDSCAPE)

            scaled = composeRule.activity.resources
            val target = scaled
            instrumentation.runOnMainSync {
                updateConfiguration(target, Configuration(target.configuration).apply { fontScale = 2f })
            }

            var orientation = Configuration.ORIENTATION_UNDEFINED
            composeRule.setContent {
                orientation = LocalConfiguration.current.orientation
                CompositionLocalProvider(LocalAppLanguage provides lang) {
                    MaterialTheme {
                        SeverityThresholdsSheet(onDismiss = {})
                    }
                }
            }
            composeRule.runOnIdle { assertEquals(Configuration.ORIENTATION_LANDSCAPE, orientation) }

            val titleHeight = composeRule.onNodeWithText(AppStrings.get("severity.thresholds.title", lang))
                .fetchSemanticsNode().boundsInRoot.height
            val minScaledLine = with(composeRule.density) { 34.dp.toPx() }
            assertTrue("title height ${titleHeight}px, expected at least ${minScaledLine}px", titleHeight >= minScaledLine)

            composeRule.onNodeWithContentDescription(totalRowDescription(lang))
                .performScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText(AppStrings.get("severity.thresholds.source", lang))
                .performScrollTo()
                .assertIsDisplayed()
        } finally {
            scaled?.let { res ->
                instrumentation.runOnMainSync {
                    updateConfiguration(res, Configuration(res.configuration).apply { fontScale = originalFontScale })
                }
            }
            scaled = null
            restoreRotation(autoRotate, userRotation, originalOrientation)
        }
    }

    private fun assertRows(lang: AppLanguage) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    SeverityThresholdsSheet(onDismiss = {})
                }
            }
        }

        composeRule.onNodeWithText(AppStrings.get("severity.thresholds.title", lang)).assertIsDisplayed()
        composeRule.onNodeWithText(AppStrings.get("severity.thresholds.col_species", lang)).assertIsDisplayed()
        PollenIndicator.entries.forEach { indicator ->
            composeRule.onNodeWithContentDescription(rowDescription(indicator, lang))
                .performScrollTo()
                .assertIsDisplayed()
        }
        composeRule.onNodeWithContentDescription(totalRowDescription(lang))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(AppStrings.get("severity.thresholds.total_note", lang))
            .performScrollTo()
            .assertIsDisplayed()
        assertEquals(
            "${AppStrings.get("severity.thresholds.row_total", lang)}: < 10, 10–100, > 100",
            totalRowDescription(lang)
        )
        assertEquals(
            "${PollenIndicator.BIRCH.icon} ${PollenIndicator.BIRCH.displayName(lang)}: < 10, 10–100, > 100",
            rowDescription(PollenIndicator.BIRCH, lang)
        )
    }

    private fun rowDescription(indicator: PollenIndicator, lang: AppLanguage): String =
        "${indicator.icon} ${indicator.displayName(lang)}: " +
            listOf(PollenSeverity.LOW, PollenSeverity.MODERATE, PollenSeverity.HIGH)
                .joinToString(", ") { severityRange(it, indicator).orEmpty() }

    private fun totalRowDescription(lang: AppLanguage): String =
        "${AppStrings.get("severity.thresholds.row_total", lang)}: " +
            listOf(PollenSeverity.LOW, PollenSeverity.MODERATE, PollenSeverity.HIGH)
                .joinToString(", ") { severityRange(it, PollenSeverity.GENERIC_THRESHOLDS).orEmpty() }

    @Suppress("DEPRECATION")
    private fun updateConfiguration(resources: Resources, configuration: Configuration) =
        resources.updateConfiguration(configuration, resources.displayMetrics)

    private fun activityOrientation(): Int = composeRule.activity.resources.configuration.orientation

    private fun rotateToLandscape() {
        val activity = composeRule.activity

        @Suppress("DEPRECATION")
        val rotation = activity.windowManager.defaultDisplay.rotation
        val sideways = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
        val landscapeNow = activityOrientation() == Configuration.ORIENTATION_LANDSCAPE
        val naturallyLandscape = landscapeNow != sideways
        val target = if (naturallyLandscape) UiAutomation.ROTATION_FREEZE_0 else UiAutomation.ROTATION_FREEZE_90
        InstrumentationRegistry.getInstrumentation().uiAutomation.setRotation(target)
        awaitActivityOrientation(Configuration.ORIENTATION_LANDSCAPE)
    }

    private fun restoreRotation(autoRotate: Boolean, userRotation: Int, originalOrientation: Int) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.setRotation(userRotation)
        if (autoRotate) automation.setRotation(UiAutomation.ROTATION_UNFREEZE)
        awaitActivityOrientation(originalOrientation)
    }

    private fun awaitActivityOrientation(expected: Int) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + 5_000
        while (activityOrientation() != expected && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(100)
        }
        instrumentation.waitForIdleSync()
    }
}
