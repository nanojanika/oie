package ee.nano.ui.common

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-port")
class MonthYearPickerLabelsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun open(lang: AppLanguage) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    MonthYearPickerDialog(initialYear = 2026, initialMonth = 12, onConfirm = { _, _ -> }, onDismiss = {})
                }
            }
        }
    }

    private fun shown(label: String): Int =
        composeRule.onAllNodes(hasText(label) and hasClickAction()).fetchSemanticsNodes().size

    @Test
    fun `the estonian month grid starts every month with a capital as the month row does`() {
        open(AppLanguage.ET)

        listOf("Jaan", "Veeb", "Mär", "Apr", "Mai", "Juun", "Juul", "Aug", "Sept", "Okt", "Nov", "Dets").forEach {
            assertEquals(it, 1, shown(it))
        }
        listOf("jaan", "okt", "dets").forEach { assertEquals(it, 0, shown(it)) }
    }

    @Test
    fun `the english month grid keeps its capitals`() {
        open(AppLanguage.EN)

        listOf("Jan", "Oct", "Dec").forEach { assertEquals(it, 1, shown(it)) }
    }
}
