package ee.nano.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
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
import ee.nano.di.androidPlatformModule
import ee.nano.di.profileModule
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.compose.koinInject
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SharedProfileStoreTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET
    private lateinit var koin: Koin
    private var injected: IUserProfileRepository? = null

    @Before
    fun setUp() {
        stopKoin()
        val app = RuntimeEnvironment.getApplication()
        koin = startKoin {
            androidContext(app)
            modules(profileModule, androidPlatformModule(app, BuildFlags.PRODUCTION))
        }.koin
    }

    @After
    fun tearDown() = stopKoin()

    @Test
    fun `the default view chosen in Seaded is published on the shared profile flow`() {
        val store = koin.get<IUserProfileRepository>()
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
        val store = koin.get<IUserProfileRepository>()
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
    fun `compose resolves the running koin, not one an earlier composition saw and that was stopped since`() {
        stopKoin()
        val app = RuntimeEnvironment.getApplication()
        val earlierKoin = startKoin {
            androidContext(app)
            modules(profileModule, androidPlatformModule(app, BuildFlags.PRODUCTION))
        }.koin
        val earlier = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var fromEarlier: IUserProfileRepository? = null
        try {
            earlier.get().setContent { fromEarlier = koinInject() }
            ShadowLooper.idleMainLooper()
        } finally {
            earlier.destroy()
        }
        assertSame(earlierKoin.get<IUserProfileRepository>(), fromEarlier)
        stopKoin()
        koin = startKoin {
            androidContext(app)
            modules(profileModule, androidPlatformModule(app, BuildFlags.PRODUCTION))
        }.koin
        val store = koin.get<IUserProfileRepository>()

        render(store)

        assertNotSame(fromEarlier, store)
    }

    @Test
    fun `nothing outside the koin module constructs a profile store`() {
        val construction = Regex("""(?<!class )\bUserProfileStore\s*\(|::UserProfileStore\b""")
        listOf("UserProfileStore(context)", "ee.nano.data.local.UserProfileStore(appContext)", "val make = ::UserProfileStore")
            .forEach { assertTrue("the check misses: $it", construction.containsMatchIn(it)) }
        listOf("class UserProfileStore(context: Context)", "koinInject<UserProfileStore>()", "lateinit var s: UserProfileStore")
            .forEach { assertFalse("the check flags: $it", construction.containsMatchIn(it)) }

        val constructing = MAIN_SOURCE_ROOTS.map(::repoFile).flatMap { main ->
            main.walkTopDown().filter { it.isFile && it.extension == "kt" }
                .filterNot { it.relativeTo(main).invariantSeparatorsPath.startsWith("ee/nano/di/") }
                .filter { construction.containsMatchIn(kotlinWithoutComments(it.readText())) }
                .map { it.name }
                .toList()
        }
        assertEquals("These build their own UserProfileStore instead of taking the Koin one: $constructing", emptyList<String>(), constructing)
    }

    private fun render(store: IUserProfileRepository) {
        val settings = settingsViewModel(profiles = store, sync = FakeSyncRoles())
        val app = appViewModel(store)
        composeRule.setContent {
            injected = koinInject<IUserProfileRepository>()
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
        assertSame("Compose must resolve this test's Koin, not a stopped one's", store, injected)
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
