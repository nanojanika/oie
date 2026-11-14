package ee.nano.ui.diary

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.SymptomMark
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
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class DayMarkAuthorShownTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val childView = EntryAuthors.of(
        ownUid = CHILD, ownNickname = "Mari", children = emptyList(),
        parents = listOf(LinkedParent(uid = PARENT, nickname = "Ema", avatar = "👩"))
    )

    private fun showMark(authorUid: String?) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET, LocalEntryAuthors provides childView) {
            MaterialTheme {
                SymptomMarkNoteDialog(
                    date               = DAY,
                    text               = "note",
                    existingLocalMark  = null,
                    existingRemoteMark = SymptomMark(id = 5L, date = DAY, notes = "note", createdAt = 1, authorUid = authorUid),
                    isChildContext     = false,
                    stationId          = PollenStation.DEFAULT.id,
                    onStationChange    = {},
                    onTextChange       = {},
                    onSave             = {},
                    onDelete           = {},
                    onDismiss          = {}
                )
            }
        }
    }

    private fun authorLine() = composeRule.onNodeWithTag(ENTRY_AUTHOR_TAG, useUnmergedTree = true)

    @Test
    fun `a child sees that the parent made a day mark in the child's data`() {
        showMark(PARENT)

        authorLine().assertTextEquals("Sisestas: Ema")
    }

    @Test
    fun `one's own day mark names oneself`() {
        showMark(CHILD)

        authorLine().assertTextEquals("Sisestas: Mari")
    }

    @Test
    fun `a day mark by someone who is not linked reads teadmata`() {
        showMark("gone")

        authorLine().assertTextEquals("Sisestas: teadmata")
    }

    @Test
    fun `a day mark from before the change shows no author`() {
        showMark(null)

        assertEquals(0, composeRule.onAllNodesWithTag(ENTRY_AUTHOR_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Sisestas:", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    private companion object {
        const val CHILD = "kid"
        const val PARENT = "parent"
        const val DAY = "2026-10-17"
    }
}
