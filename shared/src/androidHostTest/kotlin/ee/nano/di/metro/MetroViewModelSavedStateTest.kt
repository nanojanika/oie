package ee.nano.di.metro

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.createGraph
import dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.MetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import dev.zacsweers.metrox.viewmodel.ViewModelGraph
import dev.zacsweers.metrox.viewmodel.metroViewModel
import ee.nano.testsupport.RobolectricSdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import kotlin.reflect.KClass

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class MetroViewModelSavedStateTest {

    @Test
    fun `an owner's view model gets its handle from the owner's saved state and the rest from the graph`() {
        val graph = createGraph<ProbeGraph>()
        val first = Robolectric.buildActivity(ComponentActivity::class.java).create()
        val restored = try {
            val before = ViewModelProvider.create(first.get(), graph.metroViewModelFactory)[ProbeViewModel::class]
            assertSame(graph.dependency, before.dependency)
            before.savedState["marker"] = 2
            val saved = Bundle().also { first.saveInstanceState(it) }
            Robolectric.buildActivity(ComponentActivity::class.java).create(saved)
        } finally {
            first.destroy()
        }
        try {
            var after: ProbeViewModel? = null
            restored.get().setContent {
                CompositionLocalProvider(LocalMetroViewModelFactory provides graph.metroViewModelFactory) { after = metroViewModel() }
            }
            restored.start().resume().visible()
            ShadowLooper.idleMainLooper()

            val made = checkNotNull(after) { "the composition made no view model" }
            assertEquals(2, made.savedState.get<Int>("marker"))
            assertSame(graph.dependency, made.dependency)
        } finally {
            restored.destroy()
        }
    }
}

abstract class ProbeScope private constructor()

@DependencyGraph(ProbeScope::class)
interface ProbeGraph : ViewModelGraph {
    val dependency: ProbeDependency
}

class ProbeDependency

class ProbeViewModel(val dependency: ProbeDependency, val savedState: SavedStateHandle) : ViewModel()

@BindingContainer
@ContributesTo(ProbeScope::class)
object ProbeBindings {
    @Provides
    @SingleIn(ProbeScope::class)
    fun provideDependency(): ProbeDependency = ProbeDependency()
}

@Inject
@ContributesBinding(ProbeScope::class)
class ProbeViewModelFactoryRoot(
    override val viewModelProviders: Map<KClass<out ViewModel>, () -> ViewModel>,
    override val assistedFactoryProviders: Map<KClass<out ViewModel>, () -> ViewModelAssistedFactory>,
    override val manualAssistedFactoryProviders: Map<KClass<out ManualViewModelAssistedFactory>, () -> ManualViewModelAssistedFactory>,
) : MetroViewModelFactory()

@Inject
@ViewModelAssistedFactoryKey(ProbeViewModel::class)
@ContributesIntoMap(ProbeScope::class)
class ProbeViewModelFactory(private val dependency: ProbeDependency) : ViewModelAssistedFactory {
    override fun create(extras: CreationExtras): ProbeViewModel = ProbeViewModel(dependency, extras.createSavedStateHandle())
}
