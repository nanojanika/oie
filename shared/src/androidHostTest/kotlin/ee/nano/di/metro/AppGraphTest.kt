package ee.nano.di.metro

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import ee.nano.app.BuildFlags
import ee.nano.data.local.AndroidDatabaseBuilderFactory
import ee.nano.data.repository.AndroidCsvFilePlatform
import ee.nano.data.repository.JvmCacheFileSystem
import ee.nano.notification.AndroidInstallReplanMarker
import ee.nano.testsupport.RobolectricSdk
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class AppGraphTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val graph = createAppGraph(app, BuildFlags.PRODUCTION)

    @Test
    fun `phase 3 leaf seams resolve to android's implementations`() {
        assertSame(BuildFlags.PRODUCTION, graph.buildFlags)
        assertTrue(graph.databaseBuilderFactory is AndroidDatabaseBuilderFactory)
        assertTrue(graph.cacheFileSystem is JvmCacheFileSystem)
        assertTrue(graph.csvFilePlatform is AndroidCsvFilePlatform)
        assertTrue(graph.installReplanMarker is AndroidInstallReplanMarker)
        graph.httpClientEngine.close()
        graph.analysisRunner
    }

    @Test
    fun `scoped bindings are one instance per graph`() {
        assertSame(graph.clock, graph.clock)
        assertSame(graph.applicationScope, graph.applicationScope)
        assertSame(graph.profilePrefs, graph.profilePrefs)
        assertNotSame(graph.profilePrefs, graph.reminderFireLogPrefs)
        assertNotSame(graph.ioDispatcher, graph.defaultDispatcher)
        assertNotSame(graph.clock, createAppGraph(app, BuildFlags.PRODUCTION).clock)
    }

    @Test
    fun `the process graph is created once`() {
        val first = initAppGraph(app, BuildFlags.PRODUCTION)
        assertSame(first, initAppGraph(app, BuildFlags.PRODUCTION.copy(debug = true)))
        assertSame(first, appGraph)
    }
}
