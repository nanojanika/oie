package ee.nano.ui.common

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ContextChipToggleTest {

    private companion object {
        const val CHIP_EDGE_INSET_PX = 12f
    }

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET
    private val profile = UserProfile(nickname = "Mina", avatar = "🦊")
    private val context = SelectedAppContext(dateRangePreset = DateRangePreset.DAYS_30, station = PollenStation.TALLINN)
    private var expanded by mutableStateOf(false)
    private var toggles = 0

    private fun text(key: String) = AppStrings.get(key, lang)

    private fun show(showPeriod: Boolean, language: AppLanguage = lang) {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides language) {
                MaterialTheme {
                    CompactSharedContextSummary(
                        selectedContext = context,
                        expanded = expanded,
                        onToggleExpanded = {
                            toggles++
                            expanded = !expanded
                        },
                        profile = profile,
                        showPlace = true,
                        showPeriod = showPeriod
                    )
                }
            }
        }
    }

    private fun row() = composeRule.onNode(hasContentDescription(text("context.summary_cd"), substring = true))

    private fun stateIs(value: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, value)

    @Test
    fun `a tap on the first or the last chip opens and then closes the header`() {
        show(showPeriod = true)

        row().performTouchInput { click(Offset(CHIP_EDGE_INSET_PX, centerY)) }
        composeRule.runOnIdle { assertEquals(true, expanded) }
        row().performTouchInput { click(Offset(width - CHIP_EDGE_INSET_PX, centerY)) }
        composeRule.runOnIdle { assertEquals(false, expanded) }
        assertEquals(2, toggles)
    }

    @Test
    fun `the row is one button that says its state and what a tap does`() {
        show(showPeriod = true)

        row().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        row().assert(stateIs(text("a11y.collapsed")))
        row().assert(hasClickAction())
        assertEquals(
            text("context.open_options"),
            row().fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)?.label
        )
        composeRule.onAllNodes(hasText("🦊 Mina")).assertCountEquals(0)

        row().performSemanticsAction(SemanticsActions.OnClick)

        row().assert(stateIs(text("a11y.expanded")))
        assertEquals(
            text("context.close_options"),
            row().fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)?.label
        )
    }

    @Test
    fun `the row reads only the chips it shows`() {
        show(showPeriod = false)

        val description = row().fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        assertEquals(
            "${text("context.summary_cd")}: ${text("context.person")} 🦊 Mina, ${text("context.place")} ${PollenStation.TALLINN.name(lang)}",
            description
        )
        assertFalse(description.contains(text("context.period")))
    }

    @Test
    fun `the open and close labels are in both languages`() {
        listOf("context.open_options", "context.close_options", "a11y.expanded", "a11y.collapsed").forEach { key ->
            assertFalse(key, AppStrings.get(key, AppLanguage.ET).isBlank())
            assertFalse(key, AppStrings.get(key, AppLanguage.EN).isBlank())
            assertFalse(key, AppStrings.get(key, AppLanguage.ET) == AppStrings.get(key, AppLanguage.EN))
        }
    }
}
