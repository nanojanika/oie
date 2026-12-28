package ee.nano.ui.diary

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class CoParentAuthorShownTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val parents = listOf(LinkedParent(PARENT_A, "Ema", "👩"), LinkedParent(PARENT_B, "Isa", "👨"))

    private val parentAOnChild = buildCalendarSectionState(
        CalendarSyncedInputs(
            context = SelectedAppContext(activePerson = PersonTarget.LinkedChild(CHILD)),
            profile = UserProfile(nickname = "Ema", firebaseUid = PARENT_A),
            linkedChildren = listOf(LinkedChild(uid = CHILD, nickname = "Mari", avatar = "🧒", colorIndex = 0)),
            childrenLinkedParents = mapOf(CHILD to parents)
        ),
        CalendarLocalInputs()
    ).entryAuthors

    private val childOnOwn = buildCalendarSectionState(
        CalendarSyncedInputs(profile = UserProfile(nickname = "Mari", firebaseUid = CHILD), linkedParents = parents),
        CalendarLocalInputs()
    ).entryAuthors

    private fun showPlain(authors: EntryAuthors, content: @Composable () -> Unit) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET, LocalEntryAuthors provides authors) { MaterialTheme { content() } }
    }

    private fun showThemed(authors: EntryAuthors, content: @Composable () -> Unit) = composeRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET, LocalEntryAuthors provides authors) {
            PollenPreviewTheme { ProvideAppWindow { content() } }
        }
    }

    @Composable
    private fun Mark(authorUid: String) {
        SymptomMarkNoteDialog(
            date = DAY,
            text = "note",
            existingLocalMark = null,
            existingRemoteMark = SymptomMark(id = 5L, date = DAY, notes = "note", createdAt = 1, authorUid = authorUid),
            isChildContext = true,
            stationId = PollenStation.DEFAULT.id,
            onStationChange = {},
            onTextChange = {},
            onSave = {},
            onDelete = {},
            onDismiss = {}
        )
    }

    @Composable
    private fun Entry(authorUid: String) {
        DiaryEntrySheet(
            initialData = DiaryInitialData(
                dateStr = DAY,
                displayDate = "17.10.2026",
                existingEntry = DiaryEntry(id = 3L, date = DAY, authorUid = authorUid),
                initialSelectedSymptoms = emptyMap(),
                initialAllergens = emptyList(),
                pollenSummary = emptyList()
            ),
            allSymptoms = emptyList(),
            onSave = { _, _, _ -> },
            onDelete = {},
            onAddCustomSymptom = { _, _ -> },
            onUpdateSymptomRecord = {},
            onDeleteSymptomRecord = {},
            onDismiss = {},
            personLabel = "Mari"
        )
    }

    @Composable
    private fun Course(authorUid: String) {
        MedicationPickerSheet(
            medications = listOf(MedicationRecord(id = 7L, name = "Proovirohi", isCustom = true)),
            initialEntry = MedicationEntry(id = 9L, medicationId = 7L, startDate = DAY, authorUid = authorUid),
            targetPersonName = "Mari",
            onSave = {},
            onAddCustomMedication = {},
            onDismiss = {}
        )
    }

    private fun authorLine() = composeRule.onNodeWithTag(ENTRY_AUTHOR_TAG, useUnmergedTree = true)

    @Test
    fun `parent A sees parent B's name on B's day mark`() {
        showPlain(parentAOnChild) { Mark(PARENT_B) }

        authorLine().assertTextEquals("Sisestas: Isa")
    }

    @Test
    fun `parent A sees parent B's name on B's diary entry`() {
        showThemed(parentAOnChild) { Entry(PARENT_B) }

        authorLine().assertTextEquals("Sisestas: Isa")
    }

    @Test
    fun `parent A sees parent B's name on B's course`() {
        showThemed(parentAOnChild) { Course(PARENT_B) }

        authorLine().assertTextEquals("Sisestas: Isa")
    }

    @Test
    fun `the child sees the first parent's name on a day mark`() {
        showPlain(childOnOwn) { Mark(PARENT_A) }

        authorLine().assertTextEquals("Sisestas: Ema")
    }

    @Test
    fun `the child sees the second parent's name on a diary entry`() {
        showThemed(childOnOwn) { Entry(PARENT_B) }

        authorLine().assertTextEquals("Sisestas: Isa")
    }

    @Test
    fun `a former parent who is no longer linked reads teadmata to a parent`() {
        showPlain(parentAOnChild) { Mark("former-parent") }

        authorLine().assertTextEquals("Sisestas: teadmata")
    }

    @Test
    fun `a former parent reads teadmata to the child`() {
        showThemed(childOnOwn) { Course("former-parent") }

        authorLine().assertTextEquals("Sisestas: teadmata")
    }

    private companion object {
        const val CHILD = "kid"
        const val PARENT_A = "pa"
        const val PARENT_B = "pb"
        const val DAY = "2026-10-17"
    }
}
