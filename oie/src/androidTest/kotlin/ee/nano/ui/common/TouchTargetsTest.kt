package ee.nano.ui.common

import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.AVATAR_OPTIONS
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.diary.MedicationCatalogItem
import ee.nano.ui.diary.SymptomPicker
import ee.nano.ui.settings.DependentAvatarPicker
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TouchTargetsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun chipTrailingActionHas48dpTargetAndLeavesTheChipBodyAlone() {
        var actions = 0
        var longActions = 0
        var chipClicks = 0
        composeRule.setContent {
            MaterialTheme {
                ChipWithTrailingAction(
                    actionLabel = "Delete",
                    onAction = { actions++ },
                    onLongAction = { longActions++ },
                    actionTestTag = "action"
                ) {
                    AssistChip(
                        onClick = { chipClicks++ },
                        label = { Text("🤧 Morning") },
                        trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
                        modifier = Modifier.testTag("chip")
                    )
                }
            }
        }

        composeRule.onNodeWithTag("action")
            .assertTouchTargetIsAtLeast(MIN_TOUCH_TARGET)
            .performClick()
        composeRule.onNodeWithTag("action").performTouchInput { longClick() }
        composeRule.onNodeWithTag("chip").performTouchInput { click(Offset(8.dp.toPx(), centerY)) }

        composeRule.runOnIdle {
            assertEquals(1, actions)
            assertEquals(1, longActions)
            assertEquals(1, chipClicks)
        }
    }

    @Test
    fun customSymptomEditTargetIs48dpOpensTheEditorAndDoesNotToggle() {
        val toggles = mutableListOf<Long>()
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    SymptomPicker(
                        allSymptoms = listOf(SymptomRecord(id = 7, nameEt = "Minu sümptom", icon = "🌀", isCustom = true)),
                        selectedSymptoms = emptyMap(),
                        onToggle = { id, _ -> toggles += id },
                        onAddCustom = { _, _ -> },
                        onEditCustom = {},
                        onDeleteCustom = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("symptom-edit-7")
            .assertTouchTargetIsAtLeast(MIN_TOUCH_TARGET)
            .performClick()

        composeRule.onNodeWithText("Minu sümptom").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(emptyList<Long>(), toggles) }
    }

    @Test
    fun avatarCirclesStay40dpWithNonOverlapping48dpTargets() {
        var chosen = ""
        composeRule.setContent {
            MaterialTheme {
                DependentAvatarPicker(selected = AVATAR_OPTIONS.first(), onSelect = { chosen = it })
            }
        }

        val first = composeRule.onNodeWithTag("avatar-option-${AVATAR_OPTIONS[0]}")
        val second = composeRule.onNodeWithTag("avatar-option-${AVATAR_OPTIONS[1]}")
        AVATAR_OPTIONS.forEach { emoji ->
            composeRule.onNodeWithTag("avatar-option-$emoji")
                .assertWidthIsEqualTo(40.dp)
                .assertTouchTargetIsAtLeast(MIN_TOUCH_TARGET)
        }
        val pitch = second.fetchSemanticsNode().boundsInRoot.left - first.fetchSemanticsNode().boundsInRoot.left
        assertTrue("avatar pitch ${pitch}px", pitch >= with(composeRule.density) { MIN_TOUCH_TARGET.toPx() } - 0.5f)

        composeRule.onNodeWithTag("avatar-option-${AVATAR_OPTIONS.last()}").performClick()
        composeRule.runOnIdle { assertEquals(AVATAR_OPTIONS.last(), chosen) }
    }

    @Test
    fun widthOnlyDayChipKeeps44dpWidthAnd48dpTouchTarget() {
        composeRule.setContent {
            MaterialTheme {
                FilterChip(
                    selected = false,
                    onClick = {},
                    label = { Text("31") },
                    modifier = Modifier.width(44.dp).testTag("day-chip")
                )
            }
        }

        composeRule.onNodeWithTag("day-chip")
            .assertWidthIsEqualTo(44.dp)
            .assertTouchTargetIsAtLeast(MIN_TOUCH_TARGET)
    }

    @Test
    fun catalogRowButtonsAreLaidOutAt48dp() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    MedicationCatalogItem(MedicationRecord(id = 1, name = "Mymed", isCustom = true), onEdit = {}, onDelete = {})
                }
            }
        }

        listOf("Edit medication: Mymed", "Delete: Mymed").forEach { label ->
            composeRule.onNodeWithContentDescription(label)
                .assertWidthIsAtLeast(40.dp)
                .assertHeightIsAtLeast(40.dp)
                .assertTouchTargetIsAtLeast(MIN_TOUCH_TARGET)
        }
        val edit = composeRule.onNodeWithContentDescription("Edit medication: Mymed").fetchSemanticsNode().boundsInRoot
        val delete = composeRule.onNodeWithContentDescription("Delete: Mymed").fetchSemanticsNode().boundsInRoot
        val pitch = delete.center.x - edit.center.x
        assertTrue("button pitch ${pitch}px", pitch >= with(composeRule.density) { MIN_TOUCH_TARGET.toPx() } - 0.5f)
    }

    private fun SemanticsNodeInteraction.assertTouchTargetIsAtLeast(min: Dp): SemanticsNodeInteraction {
        val bounds = fetchSemanticsNode().touchBoundsInRoot
        val minPx = with(composeRule.density) { min.toPx() }
        assertTrue("touch width ${bounds.width}px < $minPx px", bounds.width >= minPx - 0.5f)
        assertTrue("touch height ${bounds.height}px < $minPx px", bounds.height >= minPx - 0.5f)
        return this
    }
}
