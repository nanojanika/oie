package ee.nano.ui.diary

import android.app.Application
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp-port")
class DoseTakenAnnouncementTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val course = MedicationEntry(id = 9L, medicationId = 7L, startDate = "2026-06-01", remoteId = 900L)
    private val medicine = MedicationRecord(id = 7L, name = "Proovirohi", isCustom = true)

    private val accessibility: AccessibilityManager
        get() = ApplicationProvider.getApplicationContext<Context>().getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager

    @Before
    fun screenReaderOn() {
        shadowOf(accessibility).setEnabled(true)
        shadowOf(accessibility).setTouchExplorationEnabled(true)
    }

    @Suppress("DEPRECATION")
    private fun announcements(): List<String> =
        shadowOf(accessibility).sentAccessibilityEvents
            .filter { it.eventType == AccessibilityEvent.TYPE_ANNOUNCEMENT }
            .map { it.text.joinToString("") }

    private fun show(content: @Composable () -> Unit) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) { MaterialTheme { content() } }
    }

    private fun showDaySheet() = show {
        var taken by remember { mutableStateOf(emptySet<Long>()) }
        MedicationDayContent(
            dateStr = TODAY,
            entries = listOf(course),
            medications = mapOf(7L to medicine),
            localEntryIds = setOf(9L),
            takenEntryIds = taken,
            onMarkTaken = { taken = taken + it },
            onUnmarkTaken = { taken = taken - it },
            onEdit = {},
            onDelete = {},
            lang = AppLanguage.ET,
            today = TODAY
        )
    }

    private fun showCourseList() = show {
        var taken by remember { mutableStateOf(emptySet<Long>()) }
        MedicationListSection(
            entries = listOf(course),
            medications = listOf(medicine),
            onEdit = {},
            onDelete = {},
            onAdd = {},
            today = TODAY,
            takenToday = taken,
            onMarkTaken = { taken = taken + it },
            onUnmarkTaken = { taken = taken - it }
        )
    }

    private fun assertOneButtonForMarkAndUndo() {
        val mark = composeRule.onNodeWithText("Märgi võetuks").fetchSemanticsNode().id
        composeRule.onNodeWithText("Märgi võetuks").performClick()
        composeRule.waitForIdle()
        assertEquals(
            "Märgi võtmata is a new node, so the screen reader loses its place",
            mark,
            composeRule.onNodeWithText("Märgi võtmata").fetchSemanticsNode().id
        )
        composeRule.onNodeWithText("Märgi võtmata").performClick()
        composeRule.waitForIdle()
        assertEquals("Märgi võetuks is a new node after undo", mark, composeRule.onNodeWithText("Märgi võetuks").fetchSemanticsNode().id)
    }

    @Test
    fun `the day sheet marks and undoes with one button, so the screen reader keeps its place`() {
        showDaySheet()
        assertOneButtonForMarkAndUndo()
    }

    @Test
    fun `the course list marks and undoes with one button, so the screen reader keeps its place`() {
        showCourseList()
        assertOneButtonForMarkAndUndo()
    }

    @Test
    fun `marking a dose in the day sheet announces it, and undoing it announces that`() {
        showDaySheet()

        composeRule.onNodeWithText("Märgi võetuks").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("Proovirohi: võetud"), announcements())

        composeRule.onNodeWithText("Märgi võtmata").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("Proovirohi: võetud", "Proovirohi: võtmine tühistatud"), announcements())
    }

    @Test
    fun `marking today's dose in the course list announces it, and undoing it announces that`() {
        showCourseList()

        composeRule.onNodeWithText("Märgi võetuks").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("Proovirohi: võetud"), announcements())

        composeRule.onNodeWithText("Märgi võtmata").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("Proovirohi: võetud", "Proovirohi: võtmine tühistatud"), announcements())
    }

    @Test
    fun `the announcement names the medicine in both languages`() {
        assertEquals("Proovirohi: võetud", doseTakenAnnouncement("Proovirohi", taken = true, AppLanguage.ET))
        assertEquals("Proovirohi: võtmine tühistatud", doseTakenAnnouncement("Proovirohi", taken = false, AppLanguage.ET))
        assertEquals("Proovirohi: taken", doseTakenAnnouncement("Proovirohi", taken = true, AppLanguage.EN))
        assertEquals("Proovirohi: dose removed", doseTakenAnnouncement("Proovirohi", taken = false, AppLanguage.EN))
    }

    private companion object {
        const val TODAY = "2026-06-10"
    }
}
