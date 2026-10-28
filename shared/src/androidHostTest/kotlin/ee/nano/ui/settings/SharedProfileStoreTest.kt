package ee.nano.ui.settings

import ee.nano.di.metro.AppGraph
import ee.nano.di.metro.createAppGraph
import android.app.Application
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ee.nano.app.BuildFlags
import ee.nano.domain.enum.DefaultTab
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.appViewModel
import ee.nano.testsupport.settingsViewModel
import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SharedProfileStoreTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET
    private lateinit var graph: AppGraph

    @Before
    fun setUp() {
        graph = createAppGraph(RuntimeEnvironment.getApplication(), BuildFlags.PRODUCTION)
    }

    @Test
    fun `the default view chosen in Seaded is published on the shared profile flow`() {
        val store = graph.userProfileRepository
        assertEquals(DefaultTab.SYMPTOM, store.profileFlow.value.resolvedDefaultTab)

        render(store)
        composeRule.onNodeWithText(AppStrings.get("settings.default_allergy", lang))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(
            "The shared store's profileFlow (Seaded's profile) must carry the new default view",
            DefaultTab.ALLERGY,
            store.profileFlow.value.defaultTab
        )
    }

    @Test
    fun `a theme picked in Seaded is stored and redraws Seaded with it`() {
        val store = graph.userProfileRepository
        assertEquals(ThemeMode.LIGHT, store.themeModeFlow.value)

        render(store)
        composeRule.onNodeWithText(AppStrings.get("settings.theme_dark", lang))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(ThemeMode.DARK, store.themeModeFlow.value)
        composeRule.onNodeWithText(AppStrings.get("settings.theme_dark", lang)).assertIsSelected()
    }

    @Test
    fun `nothing outside the DI bindings constructs a profile store`() {
        val construction = Regex("""(?<!class )\bUserProfileStore\s*\(|::UserProfileStore\b""")
        listOf("UserProfileStore(context)", "ee.nano.data.local.UserProfileStore(appContext)", "val make = ::UserProfileStore")
            .forEach { assertTrue("the check misses: $it", construction.containsMatchIn(it)) }
        listOf("class UserProfileStore(context: Context)", "graph.userProfileStore", "lateinit var s: UserProfileStore")
            .forEach { assertFalse("the check flags: $it", construction.containsMatchIn(it)) }

        val constructing = MAIN_SOURCE_ROOTS.map(::repoFile).flatMap { main ->
            main.walkTopDown().filter { it.isFile && it.extension == "kt" }
                .filterNot { it.relativeTo(main).invariantSeparatorsPath.startsWith("ee/nano/di/") }
                .filter { construction.containsMatchIn(kotlinWithoutComments(it.readText())) }
                .map { it.name }
                .toList()
        }
        assertEquals("These build their own UserProfileStore instead of taking the graph's: $constructing", emptyList<String>(), constructing)
    }

    private fun render(store: IUserProfileRepository) {
        val settings = settingsViewModel(profiles = store, sync = FakeSyncRoles())
        val app = appViewModel(store)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides lang) {
                MaterialTheme {
                    val themeMode by app.themeMode.collectAsStateWithLifecycle()
                    SettingsRoute(
                        viewModel           = settings,
                        themeMode           = themeMode,
                        onThemeModeChanged  = app::setThemeMode,
                        onEditProfile       = {},
                        onDefaultTabChanged = app::setDefaultTab
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private companion object {
        val MAIN_SOURCE_ROOTS = listOf(
            "shared/src/commonMain/kotlin",
            "shared/src/androidMain/kotlin",
            "shared/src/iosMain/kotlin",
            "androidApp/src/main/kotlin",
        )
    }
}
