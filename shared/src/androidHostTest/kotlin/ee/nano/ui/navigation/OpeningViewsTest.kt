package ee.nano.ui.navigation

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory
import ee.nano.data.local.UserProfileStore
import ee.nano.di.metro.appGraph
import ee.nano.di.metro.installTestAppGraph
import ee.nano.di.metro.testAppGraphProfileStore
import ee.nano.di.metro.uninstallTestAppGraph
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.NavSection
import ee.nano.domain.enum.StartView
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET], qualifiers = "w411dp-h891dp")
class OpeningViewsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET
    private var launch by mutableIntStateOf(0)
    private var link by mutableStateOf<LaunchNavigation?>(null)
    private lateinit var store: UserProfileStore

    @Before
    fun setUp() {
        installTestAppGraph(RuntimeEnvironment.getApplication())
        store = testAppGraphProfileStore()
    }

    @After
    fun tearDown() = uninstallTestAppGraph()

    @Test
    fun `every start view and diary tab combination opens as chosen`() {
        combinations().forEach { (view, tab) ->
            open(view, tab)
            section(view.section).assertIsSelected()
            section(NavSection.DIARY).performClick()
            diaryTab(tab).assertIsSelected()
        }
    }

    @Test
    fun `a reminder link opens Ravim and a message link opens Seaded whatever is chosen`() {
        combinations().forEach { (view, tab) ->
            open(view, tab, LaunchNavigation.DiaryMedication(targetUid = null, entryId = 7L))
            section(NavSection.DIARY).assertIsSelected()
            diaryTab(DiarySubTab.MEDICATION).assertIsSelected()

            open(view, tab, LaunchNavigation.Settings)
            section(NavSection.SETTINGS).assertIsSelected()
        }
    }

    @Test
    fun `the diary remembers its last tab until the setting is changed and a start view change leaves it alone`() {
        open(StartView.POLLEN, DiarySubTab.SYMPTOM)
        section(NavSection.DIARY).performClick()
        diaryTab(DiarySubTab.ALLERGY).performClick()
        section(NavSection.POLLEN).performClick()
        section(NavSection.DIARY).performClick()
        diaryTab(DiarySubTab.ALLERGY).assertIsSelected()

        section(NavSection.SETTINGS).performClick()
        option(StartView.DIARY.section.label(lang)).performScrollTo().performClick()
        section(NavSection.DIARY).performClick()
        diaryTab(DiarySubTab.ALLERGY).assertIsSelected()

        section(NavSection.SETTINGS).performClick()
        option(DiarySubTab.MEDICATION.label(lang)).performScrollTo().performClick()
        section(NavSection.DIARY).performClick()
        diaryTab(DiarySubTab.MEDICATION).assertIsSelected()
    }

    private fun combinations() = StartView.entries.flatMap { view -> DiarySubTab.entries.map { view to it } }

    private fun open(view: StartView, tab: DiarySubTab, request: LaunchNavigation? = null) {
        val first = launch == 0
        store.save(UserProfile(nickname = "Mari", role = UserRole.PARENT, startView = view, diaryTab = tab))
        link = request
        launch++
        if (first) {
            composeRule.setContent {
                CompositionLocalProvider(LocalMetroViewModelFactory provides appGraph.metroViewModelFactory) {
                    PollenPreviewTheme { key(launch) { AppShell(launchNavigation = link, onLaunchNavigationHandled = { link = null }) } }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun section(section: NavSection): SemanticsNodeInteraction =
        composeRule.onAllNodes(isSelectable() and (hasText(section.label(lang)) or hasContentDescription(section.label(lang))) and isRole(Role.Tab)).onLast()

    private fun diaryTab(tab: DiarySubTab): SemanticsNodeInteraction =
        composeRule.onAllNodes(isSelectable() and hasText(tab.label(lang)) and isRole(Role.Tab)).onFirst()

    private fun option(label: String): SemanticsNodeInteraction =
        composeRule.onNode(isSelectable() and hasText(label) and isRole(Role.RadioButton))

    private fun isRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)
}
