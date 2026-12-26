package ee.nano.ui.navigation

import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.MetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlin.reflect.KClass
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.SavedStateHandle
import android.content.Context
import ee.nano.data.local.UserProfileStore
import ee.nano.data.local.keyValueStore
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.StartView
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.appViewModel
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class AppViewModelTest {

    private lateinit var store: UserProfileStore
    private lateinit var vm: AppViewModel

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("user_profile", Context.MODE_PRIVATE).edit().clear().commit()
        store = profileStore()
        vm = appViewModel(store)
    }

    private fun profileStore() = UserProfileStore(RuntimeEnvironment.getApplication().keyValueStore(UserProfileStore.PREFS_NAME))

    @Test
    fun `the state starts from the store`() {
        assertEquals(store.profileFlow.value, vm.profile.value)
        assertEquals(AppLanguage.ET, vm.language.value)
        assertEquals(ThemeMode.DEFAULT, vm.themeMode.value)
        assertFalse(vm.profile.value.isSetUp)
    }

    @Test
    fun `a theme pick is stored and published before the call returns`() {
        vm.setThemeMode(ThemeMode.DARK)

        assertEquals(ThemeMode.DARK, vm.themeMode.value)
        assertEquals(ThemeMode.DARK, profileStore().getThemeMode())
    }

    @Test
    fun `a language pick is stored and published before the call returns`() {
        vm.setLanguage(AppLanguage.EN)

        assertEquals(AppLanguage.EN, vm.language.value)
        assertEquals(AppLanguage.EN, profileStore().getLanguage())
    }

    @Test
    fun `a start view and a diary tab pick are stored and published on the profile`() {
        vm.setStartView(StartView.POLLEN)
        vm.setDiaryTab(DiarySubTab.MEDICATION)

        assertEquals(StartView.POLLEN, vm.profile.value.resolvedStartView)
        assertEquals(DiarySubTab.MEDICATION, vm.profile.value.diaryTab)
        assertEquals(StartView.POLLEN to DiarySubTab.MEDICATION, store.get().let { it.startView to it.diaryTab })
    }

    @Test
    fun `setup is done once a nickname is saved, and undone by clearProfile`() {
        assertFalse(vm.profile.value.isSetUp)

        store.save(UserProfile(nickname = "Mari"))
        assertTrue(vm.profile.value.isSetUp)
        assertEquals(store.isSetupComplete(), vm.profile.value.isSetUp)

        store.clearProfile()
        assertFalse(vm.profile.value.isSetUp)
        assertEquals(store.isSetupComplete(), vm.profile.value.isSetUp)
    }

    @Test
    fun `coming to the foreground gives the sync listeners that gave up a fresh round`() {
        val sync = FakeSyncRoles()
        appViewModel(store, sync).onForeground()
        assertEquals(listOf("retryGivenUpListeners"), sync.calls.map { it.name })
    }

    @Test
    fun `the shell's deletion flag is the account role's`() {
        val sync = FakeSyncRoles()
        val vm = appViewModel(store, sync)
        assertFalse(vm.accountDeletionRunning.value)

        sync.accountDeletionRunning.value = true
        assertTrue(vm.accountDeletionRunning.value)

        sync.accountDeletionRunning.value = false
        assertFalse(vm.accountDeletionRunning.value)
    }

    @Test
    fun `it takes no saved state handle, since MainActivity makes it before super onCreate`() {
        val parameters = AppViewModel::class.java.constructors.flatMap { it.parameterTypes.toList() }
        assertFalse(parameters.toString(), SavedStateHandle::class.java in parameters)
    }

    @Test
    fun `the instance made before onCreate is the one the compose content gets`() {
        val factory = OnlyAppViewModelFactory { appViewModel(store) }
        val controller = Robolectric.buildActivity(ComponentActivity::class.java)
        try {
            val activity = controller.get()
            val early = ViewModelProvider.create(activity, factory)[AppViewModel::class]
            assertEquals(ThemeMode.DEFAULT, early.themeMode.value)
            controller.create()
            var fromCompose: AppViewModel? = null
            activity.setContent {
                CompositionLocalProvider(LocalMetroViewModelFactory provides factory) { fromCompose = metroViewModel() }
            }
            controller.start().resume().visible()
            ShadowLooper.idleMainLooper()

            assertSame(early, fromCompose)
        } finally {
            controller.destroy()
        }
    }

    private class OnlyAppViewModelFactory(make: () -> AppViewModel) : MetroViewModelFactory() {
        override val viewModelProviders: Map<KClass<out ViewModel>, () -> ViewModel> = mapOf(AppViewModel::class to make)
    }

}
