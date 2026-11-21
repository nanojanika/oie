package ee.nano.ui.settings

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ee.nano.app.BuildFlags
import ee.nano.app.LocalBuildFlags
import ee.nano.data.repository.StudyVariantRepositoryImpl
import ee.nano.domain.enum.StudyVariant
import ee.nano.testsupport.FakeKeyValueStore
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.settingsViewModel
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.theme.PollenPreviewTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class StudyVariantSettingsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<SettingsEvent>()

    private fun show(flags: BuildFlags, variant: StudyVariant = StudyVariant.A) = composeRule.setContent {
        CompositionLocalProvider(LocalBuildFlags provides flags) {
            PollenPreviewTheme {
                SettingsScreen(state = SettingsScreenState(studyVariant = variant), linkCalls = ChildLinkCalls.NONE) { events += it }
            }
        }
    }

    @Test
    fun `a release build has no study variant row`() {
        show(BuildFlags.PRODUCTION, StudyVariant.B)

        assertTrue(composeRule.onAllNodesWithTag(STUDY_VARIANT_PICKER_TAG).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Uuringu variant").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `a debug build shows the row and a tap asks for that variant`() {
        show(BuildFlags.PRODUCTION.copy(debug = true))

        composeRule.onNodeWithText("Uuringu variant").performScrollTo()
        composeRule.onNodeWithText("A – praegune päevik").assertIsSelected()
        composeRule.onNodeWithText("B – ühtne sisestusvorm").performScrollTo().performClick()

        assertEquals(listOf<SettingsEvent>(SettingsEvent.StudyVariantChanged(StudyVariant.B)), events)
    }

    @Test
    fun `the settings view model sets the variant through the store`() {
        val variants = StudyVariantRepositoryImpl(FakeKeyValueStore(), switchable = true)
        val viewModel = settingsViewModel(sync = FakeSyncRoles(), studyVariants = variants)

        viewModel.setStudyVariant(StudyVariant.B)

        assertEquals(StudyVariant.B, variants.variant.value)
        assertEquals(StudyVariant.B, viewModel.refreshUiState().value.studyVariant)
    }
}
