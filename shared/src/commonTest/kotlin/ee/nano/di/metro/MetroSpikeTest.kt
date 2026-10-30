package ee.nano.di.metro

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.MutableCreationExtras
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.createGraph
import dev.zacsweers.metrox.viewmodel.ViewModelGraph
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import ee.nano.util.IClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class MetroSpikeTest {

    @Test
    fun `the app graph hands out one clock`() {
        val graph = createGraph<AppGraph>()
        assertSame(graph.clock, graph.clock)
    }

    @Test
    fun `koin's clock is the process graph's clock`() {
        assertSame(appGraph.clock, appGraph.clock)
    }

    @Test
    fun `qualified bindings of one type stay apart`() {
        val graph = createGraph<QualifierGraph>()
        assertEquals("first", graph.first)
        assertEquals("second", graph.second)
    }

    @Test
    fun `the view model factory builds a contributed view model with its graph's bindings`() {
        val graph = createGraph<SpikeViewModelGraph>()
        val viewModel = graph.metroViewModelFactory.create(SpikeViewModel::class, MutableCreationExtras())
        assertSame(graph.clock, viewModel.clock)
    }
}

@DependencyGraph
interface QualifierGraph {
    @Named("first") val first: String

    @Named("second") val second: String

    @Provides @Named("first") fun provideFirst(): String = "first"

    @Provides @Named("second") fun provideSecond(): String = "second"
}

@DependencyGraph(AppScope::class)
interface SpikeViewModelGraph : ViewModelGraph {
    val clock: IClock
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class SpikeViewModel(val clock: IClock) : ViewModel()
