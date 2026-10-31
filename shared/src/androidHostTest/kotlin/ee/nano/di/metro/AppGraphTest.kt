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
    fun `phase 4 roles share one instance, as koin's binds did`() {
        assertSame(graph.userProfileStore, graph.userProfileRepository)
        assertSame(graph.userProfileStore, graph.personCacheRepository)
        assertSame(graph.userProfileStore, graph.syncProfileStore)
        assertSame(graph.medicationRepository, graph.medicationCatalog)
        assertSame(graph.medicationRepository, graph.medicationCourses)
        assertSame(graph.medicationRepository, graph.medicationTakenLogs)
        assertSame(graph.pollenForecastRepository, graph.pollenForecastRepositoryRole)
        assertSame(graph.medicationChangeSignal, graph.medicationChangeSignal)
        assertSame(graph.dayWriteLocks, graph.dayWriteLocks)
    }

    @Test
    fun `phase 4 data layer resolves over one database`() {
        val database = graph.diaryDatabase
        try {
            assertSame(database, graph.diaryDatabase)
            assertSame(graph.diaryDao, graph.diaryDao)
            graph.symptomDao
            graph.medicationDao
            graph.pollenRepository
            graph.openMeteoRemoteDataSource
            graph.diaryEntryRepository
            graph.symptomCatalogRepository
            graph.dayMarkRepository
            graph.pendingCleanupRepository
            graph.outboxRepository
            graph.localDataWipe
            graph.selectedContextRepository
            graph.pendingExportFileStore
            graph.csvFileWriter
        } finally {
            graph.httpClient.close()
            database.close()
        }
    }

    @Test
    fun `the process graph is created once`() {
        val first = initAppGraph(app, BuildFlags.PRODUCTION)
        assertSame(first, initAppGraph(app, BuildFlags.PRODUCTION.copy(debug = true)))
        assertSame(first, appGraph)
    }
}
