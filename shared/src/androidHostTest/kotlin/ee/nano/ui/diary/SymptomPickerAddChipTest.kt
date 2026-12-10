package ee.nano.ui.diary

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SymptomPickerAddChipTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val enabled = mutableStateOf(true)
    private val addLabel = AppStrings.get("symptom.add_custom", AppLanguage.ET)

    private fun picker() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    Box(Modifier.width(600.dp)) {
                        SymptomPicker(
                            allSymptoms = listOf(
                                SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧"),
                                SymptomRecord(id = 2, nameEt = "Nohu", icon = "👃")
                            ),
                            selectedSymptoms = emptyMap(),
                            onToggle = { _, _ -> },
                            onAddCustom = { _, _ -> },
                            onEditCustom = {},
                            onDeleteCustom = {},
                            enabled = enabled.value
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `the add chip is the first chip, right under the heading and before every symptom`() {
        picker()

        val heading = composeRule.onNodeWithText(AppStrings.get("symptom.title", AppLanguage.ET)).fetchSemanticsNode().boundsInRoot
        val add = composeRule.onNodeWithText(addLabel).fetchSemanticsNode().boundsInRoot
        val first = composeRule.onNodeWithText("🤧 Aevastamine").fetchSemanticsNode().boundsInRoot

        assertEquals("the add chip starts the row", heading.left, add.left, 1f)
        assertTrue("the add chip is under the heading", add.top >= heading.bottom)
        assertEquals("the add chip shares the first row", first.top, add.top, 1f)
        assertTrue("the add chip comes before the first symptom", add.right <= first.left)
    }

    @Test
    fun `a read-only picker shows no add chip`() {
        enabled.value = false
        picker()

        assertEquals(0, composeRule.onAllNodesWithText(addLabel).fetchSemanticsNodes().size)
    }
}
