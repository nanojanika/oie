package ee.nano.ui.diary

import android.app.Application
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import ee.nano.app.launchNavigationOf
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.notification.MedicationReminderReceiver
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.navigation.LaunchNavigation
import ee.nano.ui.navigation.courseFocusOf
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class CourseFocusTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun focus(targetUid: String?, id: Long, byRemoteId: Boolean, token: Long = 1L) =
        CourseFocus(targetUid, id, byRemoteId, token, deadlineMillis = Long.MAX_VALUE)

    private val ownRoom3 = MedicationEntry(id = 3, medicationId = 1, startDate = "2026-05-01")
    private val ownSynced = MedicationEntry(id = 4, medicationId = 1, startDate = "2026-05-01", remoteId = 900)
    private val childRemote3 = MedicationEntry(id = 3, medicationId = 1, startDate = "2026-04-01", targetUid = "child", remoteId = 3)

    @Test
    fun `an id is matched by its own kind only, in both directions`() {
        val list = listOf(childRemote3.copy(targetUid = null), ownRoom3.copy(id = 8))
        assertNull(focusedCourse(list, localEntryIds = setOf(8), focus(null, 3, byRemoteId = false), null))
        assertNull(focusedCourse(listOf(ownRoom3), localEntryIds = setOf(3), focus(null, 3, byRemoteId = true), null))

        assertEquals(ownRoom3, focusedCourse(listOf(ownRoom3), setOf(3), focus(null, 3, byRemoteId = false), null))
        assertEquals(ownSynced, focusedCourse(listOf(ownRoom3, ownSynced), setOf(3, 4), focus(null, 900, byRemoteId = true), null))
    }

    @Test
    fun `a parent's own reminder never focuses the child's course still listed`() {
        assertNull(focusedCourse(listOf(childRemote3), localEntryIds = emptySet(), focus(null, 3, byRemoteId = false), null))
        assertNull(focusedCourse(listOf(childRemote3), localEntryIds = setOf(3), focus(null, 3, byRemoteId = false), null))
        assertNull(focusedCourse(listOf(childRemote3), localEntryIds = setOf(3), focus(null, 3, byRemoteId = true), null))
        assertNull(focusedCourse(listOf(ownRoom3), setOf(3), focus("child", 3, byRemoteId = false), shownTargetUid = null))
        assertEquals(childRemote3, focusedCourse(listOf(childRemote3), emptySet(), focus("child", 3, byRemoteId = true), "child"))
    }

    @Test
    fun `the tap's person follows the shell's rule and each tap gets its own token and deadline`() {
        val tap = LaunchNavigation.DiaryMedication("me", 5L, entryIdIsRemote = true)
        val first = courseFocusOf(tap, currentUid = "me", nowMillis = 1_000L)!!
        assertNull("the signed-in uid is the user", first.targetUid)
        assertTrue(first.byRemoteId)
        assertEquals(1_000L + COURSE_FOCUS_WAIT_MS, first.deadlineMillis)
        assertNull(courseFocusOf(tap.copy(targetUid = " "), "me")!!.targetUid)
        assertEquals("child", courseFocusOf(tap.copy(targetUid = "child"), "me")!!.targetUid)
        assertNotEquals("the same course tapped again restarts", first.token, courseFocusOf(tap, "me", 1_000L)!!.token)
        assertNull("a tap without an id focuses nothing", courseFocusOf(tap.copy(entryId = -1L), "me"))
    }

    @Test
    fun `a focus restored past its deadline is not live`() {
        val saved = focus("child", 5, byRemoteId = true).copy(deadlineMillis = 2_000L)
        val bundled = with(CourseFocus.Saver) { SaverScope { true }.save(saved) }
        val restored = CourseFocus.Saver.restore(bundled!!)
        assertEquals(saved, restored)
        assertTrue(saved.isLive(nowMillis = 1_999L))
        assertFalse(saved.isLive(nowMillis = 2_000L))
    }

    @Test
    fun `the launch intent carries the id's kind, and an older one reads as a room id`() {
        val intent = Intent().putExtra(MedicationReminderReceiver.EXTRA_GOTO_DIARY_MED, true)
            .putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, 9L)
        assertEquals(LaunchNavigation.DiaryMedication(null, 9L, entryIdIsRemote = false), launchNavigationOf(intent))
        intent.putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID_IS_REMOTE, true)
        assertEquals(LaunchNavigation.DiaryMedication(null, 9L, entryIdIsRemote = true), launchNavigationOf(intent))
    }

    @Test
    fun `the focused course is scrolled into view, highlighted, reported once and unmarked later`() {
        var shown = 0
        val others = (10L..19L).map { MedicationEntry(id = it, medicationId = 1, startDate = "2026-05-02") }
        val target = ownRoom3.copy(startDate = "2020-01-01", endDate = "2020-02-01")
        val entries = others + target
        var tap by mutableStateOf<CourseFocus?>(focus(null, 3, byRemoteId = false, token = 1L))
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    Column(Modifier.size(width = 360.dp, height = 400.dp).verticalScroll(rememberScrollState())) {
                        Spacer(Modifier.height(800.dp))
                        MedicationListSection(
                            entries = entries,
                            medications = listOf(MedicationRecord(id = 1, name = "Mymed", isCustom = true)),
                            onEdit = {}, onDelete = {}, onAdd = {}, today = "2026-05-03",
                            highlight = rememberCourseHighlight(
                                focus = tap,
                                focused = focusedCourse(entries, entries.map { it.id }.toSet(), tap, null),
                                shownTargetUid = null,
                                onFocusShown = { shown++; tap = null }
                            )
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(COURSE_HIGHLIGHT_TAG).assertIsDisplayed()
        assertEquals(1, shown)

        composeRule.mainClock.advanceTimeBy(COURSE_HIGHLIGHT_MS + 500)
        composeRule.onNodeWithTag(COURSE_HIGHLIGHT_TAG).assertDoesNotExist()
        assertEquals(1, shown)
    }

    @Test
    fun `another shown person ends the highlight`() {
        var person by mutableStateOf<String?>(null)
        var tap by mutableStateOf<CourseFocus?>(focus(null, 3, byRemoteId = false))
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    MedicationListSection(
                        entries = listOf(ownRoom3), medications = emptyList(),
                        onEdit = {}, onDelete = {}, onAdd = {}, today = "2026-05-03",
                        highlight = rememberCourseHighlight(
                            focus = tap,
                            focused = focusedCourse(listOf(ownRoom3), setOf(3), tap, person),
                            shownTargetUid = person,
                            onFocusShown = { tap = null }
                        )
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithTag(COURSE_HIGHLIGHT_TAG).assertExists()

        person = "child"
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(COURSE_HIGHLIGHT_TAG).assertDoesNotExist()
    }

    @Test
    fun `a course that is not listed is never reported shown`() {
        var shown = 0
        val tap = focus(null, 3, byRemoteId = false)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    MedicationListSection(
                        entries = emptyList(), medications = emptyList(),
                        onEdit = {}, onDelete = {}, onAdd = {}, today = "2026-05-03",
                        highlight = rememberCourseHighlight(tap, focused = ownRoom3, shownTargetUid = null, onFocusShown = { shown++ })
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(COURSE_HIGHLIGHT_MS * 2)
        assertEquals("no card was placed, so the shell's timeout handles the tap", 0, shown)
    }
}
