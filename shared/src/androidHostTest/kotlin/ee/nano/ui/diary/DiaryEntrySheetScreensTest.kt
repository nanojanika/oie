package ee.nano.ui.diary

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class DiaryEntrySheetScreensTest(private val qualifiers: String, private val fontScale: Float, private val lang: AppLanguage) {

    private val composeRule = createComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() {
            RuntimeEnvironment.setQualifiers(qualifiers)
            RuntimeEnvironment.setFontScale(fontScale)
        }
    }).around(composeRule)

    private val symptom = SymptomRecord(id = 7, nameEt = "Testsümptom", icon = "🧪", isCustom = true)
    private val entry = DiaryEntry(
        id = 31L,
        date = "2026-05-04",
        timeSlot = TimeSlot.EVENING,
        notes = "Silmad sügelesid",
        stationId = 25,
        createdAt = 500L
    )
    private val saved = mutableListOf<Pair<DiaryEntry, List<DiarySymptom>>>()
    private val deleted = mutableListOf<Long>()

    @Test
    fun `an existing entry opens whole and saves only what was changed`() {
        show()

        assertOpened()
        listOf("entry.title", "entry.location", "entry.time_period", "entry.medications", "entry.notes", "entry.save", "entry.delete")
            .forEach { assertWhole(it) }
        composeRule.onNode(hasSetTextAction()).performScrollTo().performTextReplacement("Parem")
        composeRule.onNodeWithText(AppStrings.get("entry.save", lang)).performClick()

        composeRule.runOnIdle {
            val (written, symptoms) = saved.single()
            assertEquals(entry.copy(notes = "Parem", updatedAt = written.updatedAt), written)
            assertEquals(listOf(symptom.id to 4), symptoms.map { it.symptomId to it.severity })
            assertTrue(deleted.isEmpty())
        }
    }

    @Test
    fun `an existing entry is deleted after the confirmation`() {
        show()

        composeRule.onNodeWithText(AppStrings.get("entry.delete", lang)).assertIsDisplayed().performClick()
        composeRule.onNodeWithText(AppStrings.get("calendar.delete_confirm_body", lang)).assertIsDisplayed()
        composeRule.runOnIdle { assertTrue(deleted.isEmpty()) }
        composeRule.onAllNodes(hasText(AppStrings.get("calendar.delete", lang)) and hasClickAction()).onLast().performClick()

        composeRule.runOnIdle { assertEquals(listOf(entry.id), deleted) }
    }

    @Test
    fun `a read-only entry shows its values and offers neither save nor delete`() {
        show(readOnlyMessage = "Ainult vaatamiseks")

        assertOpened()
        composeRule.onNodeWithText("Ainult vaatamiseks").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(TimeSlot.MORNING.label(lang)).performScrollTo().assertIsNotEnabled()
        composeRule.onAllNodesWithText(AppStrings.get("entry.save", lang)).assertCountEquals(0)
        composeRule.onAllNodesWithText(AppStrings.get("entry.delete", lang)).assertCountEquals(0)
    }

    private fun show(readOnlyMessage: String? = null) = composeRule.setContent {
        PollenPreviewTheme(lang) {
            DiaryEntrySheet(
                initialData = DiaryInitialData(
                    dateStr = entry.date,
                    displayDate = entry.date,
                    existingEntry = entry,
                    initialSelectedSymptoms = mapOf(symptom.id to 4),
                    initialAllergens = emptyList(),
                    pollenSummary = emptyList(),
                    stationId = entry.stationId
                ),
                allSymptoms = listOf(symptom),
                onSave = { written, symptoms, _ -> saved += written to symptoms },
                onDelete = { deleted += it },
                onAddCustomSymptom = { _, _ -> },
                onUpdateSymptomRecord = {},
                onDeleteSymptomRecord = {},
                onDismiss = {},
                readOnlyMessage = readOnlyMessage
            )
        }
    }

    private fun assertOpened() {
        composeRule.onNodeWithText(TimeSlot.EVENING.label(lang)).performScrollTo().assertIsSelected()
        composeRule.onAllNodes(hasText(symptom.nameEt, substring = true) and hasClickAction()).onFirst().performScrollTo().assertIsSelected()
        composeRule.onNodeWithText(checkNotNull(entry.notes)).performScrollTo().assertIsDisplayed()
    }

    private fun assertWhole(key: String) {
        val node = composeRule.onNodeWithText(AppStrings.get(key, lang), useUnmergedTree = true).fetchSemanticsNode()
        val screenWidth = composeRule.onNode(isDialog()).fetchSemanticsNode().boundsInRoot.width
        val left = node.positionInRoot.x
        assertTrue("$key at $left leaves the screen of $screenWidth", left >= 0f && left + node.size.width <= screenWidth)
        val layout = layoutOf(node)
        assertFalse("$key is cut off at the bottom", layout.didOverflowHeight)
        assertTrue("$key has an ellipsis", (0 until layout.lineCount).none(layout::isLineEllipsized))
    }

    private fun layoutOf(node: SemanticsNode): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        val _ = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.single()
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} font {1} {2}")
        fun screens(): List<Array<Any>> =
            listOf("w320dp-h640dp-port-mdpi", "w800dp-h1280dp-port-mdpi").flatMap { screen ->
                listOf(1.0f, 1.3f, 2.0f).flatMap { font -> AppLanguage.entries.map { lang -> arrayOf<Any>(screen, font, lang) } }
            }
    }
}
