package ee.nano.di.metro

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import ee.nano.app.BuildFlags
import ee.nano.quality.prepare
import ee.nano.quality.productionSources
import ee.nano.quality.viewModelBases
import ee.nano.quality.viewModelClasses
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.kotlinWithoutComments
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class AppGraphViewModelsTest {

    @Test
    fun `every view model in the sources is a key of the graph, or made without it for a reason`() {
        val graph = createAppGraph(ApplicationProvider.getApplicationContext<Application>(), BuildFlags.PRODUCTION)
        val keys = try {
            (graph.viewModelProviders.keys + graph.assistedFactoryProviders.keys).map { checkNotNull(it.simpleName) }
                .also { assertTrue("manual assisted factories", graph.manualAssistedFactoryProviders.isEmpty()) }
        } finally {
            stop(graph)
        }

        val sources = productionSources().filterNot { it.sourceSet.startsWith("ios") }
        val main = sources.map { prepare(it.readText()) }
        val bases = viewModelBases(main)
        val names = main.flatMap { code -> viewModelClasses(code, bases).map { it.name } }
        assertEquals("view models sharing a simple name", names.size, names.toSet().size)
        val inSources = names.toSet()
        assertTrue("found only $inSources - the check would be vacuous", inSources.size >= MIN_VIEW_MODELS)

        assertEquals(keys.size, keys.toSet().size)
        val expected = inSources - MADE_WITHOUT_THE_GRAPH.keys
        assertEquals("view models the graph cannot make", emptySet<String>(), expected - keys.toSet())
        assertEquals("graph keys that are no view model in the sources", emptySet<String>(), keys.toSet() - expected)
        assertEquals("made-without entries that are no view model", emptySet<String>(), MADE_WITHOUT_THE_GRAPH.keys - inSources)

        val code = sources.joinToString("\n") { kotlinWithoutComments(it.readText()) }
        MADE_WITHOUT_THE_GRAPH.keys.forEach { name ->
            assertTrue("$name is not made with viewModel { $name(...) }", Regex("""\bviewModel\s*\{\s*$name\s*\(""").containsMatchIn(code))
            assertFalse("$name is asked of the graph", Regex("""metroViewModel\s*<\s*$name\s*>|:\s*$name\s*=\s*metroViewModel""").containsMatchIn(code))
        }
    }

    @Test
    fun `the graph makes every view model it has a key for on an owner`() {
        val app = Robolectric.buildActivity(ComponentActivity::class.java).create()
        val graph = createAppGraph(app.get().application, BuildFlags.PRODUCTION)
        try {
            val provider = ViewModelProvider.create(app.get(), graph.metroViewModelFactory)
            val classes = graph.viewModelProviders.keys + graph.assistedFactoryProviders.keys
            assertTrue("the graph has only $classes", classes.size >= MIN_VIEW_MODELS)

            val failures = classes.mapNotNull { type ->
                runCatching { provider[type] }.fold(
                    onSuccess = { made -> if (type.isInstance(made)) null else "${type.simpleName}: made ${made::class.simpleName}" },
                    onFailure = { "${type.simpleName}: $it" },
                )
            }
            ShadowLooper.idleMainLooper()
            assertEquals(emptyList<String>(), failures)
        } finally {
            app.destroy()
            ShadowLooper.idleMainLooper()
            stop(graph)
        }
    }

    private fun stop(graph: AppGraph) {
        runBlocking { withTimeout(STOP_TIMEOUT) { graph.applicationScope.coroutineContext[Job]?.cancelAndJoin() } }
        val _ = runCatching { graph.diaryDatabase.close() }
        graph.httpClient.close()
        graph.httpClientEngine.close()
    }

    private companion object {
        const val MIN_VIEW_MODELS = 8
        val STOP_TIMEOUT = 10.seconds

        val MADE_WITHOUT_THE_GRAPH = mapOf(
            "UndoViewModel" to "no constructor parameters; `rememberAppUndoController` makes it with Compose's `viewModel {}`",
        )
    }
}
