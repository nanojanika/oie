package ee.nano.di.metro

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.MutableCreationExtras
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.createGraph
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.MetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelGraph
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class MetroSpikeTest {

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
    @Named("first")
    val first: String

    @Named("second")
    val second: String

    @Provides
    @Named("first")
    fun provideFirst(): String = "first"

    @Provides
    @Named("second")
    fun provideSecond(): String = "second"
}

abstract class SpikeScope private constructor()

@DependencyGraph(SpikeScope::class)
interface SpikeViewModelGraph : ViewModelGraph {
    val clock: IClock
}

@BindingContainer
@ContributesTo(SpikeScope::class)
object SpikeClockBindings {
    @Provides
    @SingleIn(SpikeScope::class)
    fun provideClock(): IClock = DefaultClock()
}

@Inject
@ContributesBinding(SpikeScope::class)
class SpikeViewModelFactory(
    override val viewModelProviders: Map<KClass<out ViewModel>, () -> ViewModel>,
    override val assistedFactoryProviders: Map<KClass<out ViewModel>, () -> ViewModelAssistedFactory>,
    override val manualAssistedFactoryProviders: Map<KClass<out ManualViewModelAssistedFactory>, () -> ManualViewModelAssistedFactory>,
) : MetroViewModelFactory()

@Inject
@ViewModelKey
@ContributesIntoMap(SpikeScope::class)
class SpikeViewModel(val clock: IClock) : ViewModel()
