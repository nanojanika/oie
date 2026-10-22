package ee.nano.di

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import ee.nano.testsupport.RobolectricSdk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.viewmodel.koinViewModel
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ViewModelOfSavedStateTest {

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `viewModelOf passes the handle from the parameters and the rest from the graph`() {
        val dependency = Dependency()
        val koin = startKoin { modules(module { single { dependency }; viewModelOf(::ProbeViewModel) }) }.koin
        val handle = SavedStateHandle(mapOf("marker" to 1))

        val viewModel = koin.get<ProbeViewModel> { parametersOf(handle) }

        assertSame(handle, viewModel.savedState)
        assertSame(dependency, viewModel.dependency)
    }

    @Test
    fun `an owner's view model gets its handle from the owner's saved state, with no parameters given`() {
        val dependency = Dependency()
        startKoin { modules(module { single { dependency }; viewModelOf(::ProbeViewModel) }) }
        val first = Robolectric.buildActivity(ComponentActivity::class.java).create()
        val restored = try {
            val before by first.get().viewModel<ProbeViewModel>()
            assertSame(dependency, before.dependency)
            before.savedState["marker"] = 2
            val saved = Bundle().also { first.saveInstanceState(it) }
            Robolectric.buildActivity(ComponentActivity::class.java).create(saved)
        } finally {
            first.destroy()
        }
        try {
            var after: ProbeViewModel? = null
            restored.get().setContent { after = koinViewModel() }
            restored.start().resume().visible()
            ShadowLooper.idleMainLooper()

            val made = checkNotNull(after) { "the composition made no view model" }
            assertEquals(2, made.savedState.get<Int>("marker"))
            assertSame(dependency, made.dependency)
        } finally {
            restored.destroy()
        }
    }

    class Dependency

    class ProbeViewModel(val dependency: Dependency, val savedState: SavedStateHandle) : ViewModel()
}
