package ee.nano.ui.settings

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ee.nano.di.profileModule
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.sync.SyncViewModel
import ee.nano.testsupport.appViewModel
import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.compose.KoinContext
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SharedProfileStoreTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val lang = AppLanguage.ET
    private lateinit var koin: Koin

    @Before
    fun setUp() {
        stopKoin()
        val app = RuntimeEnvironment.getApplication()
        koin = startKoin {
            androidContext(app)
            modules(profileModule)
        }.koin
    }

    @After
    fun tearDown() = stopKoin()

    @Test
    fun `the default view chosen in Seaded is published on the shared profile flow`() {
        val store = koin.get<IUserProfileRepository>()
        assertEquals(UserProfile.DEFAULT_TAB_SYMPTOM, store.profileFlow.value.resolvedDefaultTab)

        render(store)
        composeRule.onNodeWithText(AppStrings.get("settings.default_allergy", lang))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(
            "The shared store's profileFlow (SyncViewModel.profile) must carry the new default view",
            UserProfile.DEFAULT_TAB_ALLERGY,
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
    fun `nothing outside the koin module constructs a profile store`() {
        val construction = Regex("""(?<!class )\bUserProfileStore\s*\(|::UserProfileStore\b""")
        listOf("UserProfileStore(context)", "ee.nano.data.local.UserProfileStore(appContext)", "val make = ::UserProfileStore")
            .forEach { assertTrue("the check misses: $it", construction.containsMatchIn(it)) }
        listOf("class UserProfileStore(context: Context)", "koinInject<UserProfileStore>()", "lateinit var s: UserProfileStore")
            .forEach { assertFalse("the check flags: $it", construction.containsMatchIn(it)) }

        val main = repoFile("oie/src/main/kotlin")
        val constructing = main.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filterNot { it.relativeTo(main).invariantSeparatorsPath.startsWith("ee/nano/di/") }
            .filter { construction.containsMatchIn(kotlinWithoutComments(it.readText())) }
            .map { it.name }
            .toList()
        assertEquals("These build their own UserProfileStore instead of taking the Koin one: $constructing", emptyList<String>(), constructing)
    }

    private fun render(store: IUserProfileRepository) {
        val sync = syncViewModel(store)
        val app = appViewModel(store)
        composeRule.setContent {
            KoinContext(context = koin) {
                CompositionLocalProvider(LocalAppLanguage provides lang) {
                    MaterialTheme {
                        val themeMode by app.themeMode.collectAsStateWithLifecycle()
                        SettingsSectionContent(
                            syncViewModel       = sync,
                            themeMode           = themeMode,
                            onThemeModeChanged  = app::setThemeMode,
                            onEditProfile       = {},
                            onDefaultTabChanged = app::setDefaultTab
                        )
                    }
                }
            }
        }
    }

    private fun syncViewModel(store: IUserProfileRepository): SyncViewModel = mockk<SyncViewModel>(relaxed = true).also { vm ->
        every { vm.profile } returns store.profileFlow
        every { vm.pairingCode } returns MutableStateFlow(null)
        every { vm.pairingStatus } returns MutableStateFlow(SyncViewModel.PairingStatus.IDLE)
        every { vm.linkedChildren } returns MutableStateFlow(emptyList())
        every { vm.linkedParentsList } returns MutableStateFlow(emptyList())
        every { vm.roleChangeRequests } returns MutableStateFlow(emptyList())
        every { vm.accountDeletionRequests } returns MutableStateFlow(emptyList())
        every { vm.roleChangePending } returns MutableStateFlow(false)
        every { vm.dependents } returns MutableStateFlow(emptyList())
        every { vm.deletingDependentIds } returns MutableStateFlow(emptySet())
        every { vm.isFirebaseAvailable } returns MutableStateFlow(false)
        every { vm.lastError } returns MutableStateFlow(null)
    }
}
