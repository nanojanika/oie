package ee.nano.di

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import org.junit.After
import org.junit.Assert.assertSame
import org.junit.Test
import org.koin.androidx.viewmodel.dsl.viewModelOf
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module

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

    class Dependency

    class ProbeViewModel(val dependency: Dependency, val savedState: SavedStateHandle) : ViewModel()
}
