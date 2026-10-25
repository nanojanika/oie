package ee.nano.di

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import ee.nano.app.BuildFlags
import ee.nano.data.local.DatabaseBuilderFactory
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.KeyValueStore
import ee.nano.data.local.MedicationDao
import ee.nano.data.local.SqlQueryLog
import ee.nano.data.local.SymptomDao
import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.OpenMeteoRemoteDataSource
import ee.nano.data.repository.CacheFileSystem
import ee.nano.data.repository.CsvFilePlatform
import ee.nano.domain.repository.ICsvFileWriter
import ee.nano.domain.repository.IMedicationCatalog
import ee.nano.domain.repository.IMedicationCourses
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IMedicationTakenLogs
import ee.nano.domain.repository.IPendingExportFileStore
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.notification.InstallReplanMarker
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.recordingAppLog
import ee.nano.util.IClock
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.Koin
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.definition.BeanDefinition
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.test.verify.verify
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.reflect.KClass
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame

@OptIn(KoinExperimentalAPI::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SharedModulesVerifyTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    @AfterTest
    fun tearDown() {
        GlobalContext.getOrNull()?.getOrNull<CoroutineScope>()?.cancel()
        stopKoin()
    }

    private fun startGraph(flags: BuildFlags): Koin = startKoin {
        androidContext(app)
        modules(commonModules + androidPlatformModule(app, flags))
    }.koin

    @Test
    fun `the shared graph starts on android and every entry point resolves`() {
        val koin = startGraph(DEBUG_FLAGS)
        val db = koin.get<DiaryDatabase>()
        val client = koin.get<HttpClient>()
        try {
            assertNotNull(db)
            assertNotNull(koin.get<IPollenRepository>())
            assertNotNull(koin.get<IUserProfileRepository>())
            assertNotNull(koin.get<ICsvFileWriter>())
            assertNotNull(koin.get<IPendingExportFileStore>())
            assertNotNull(client)
            assertSame(db.diaryDao(), koin.get<DiaryDao>())
        } finally {
            client.close()
            db.close()
        }
    }

    @Test
    fun `both profile roles are the one user profile store single`() {
        val koin = startGraph(DEBUG_FLAGS)
        val store = koin.get<UserProfileStore>()

        assertSame(store, koin.get<IUserProfileRepository>())
        assertSame(store, koin.get<IPersonCacheRepository>())
        assertSame(store, koin.get<ISyncProfileStore>())
    }

    @Test
    fun `every medication role is the one medication repository single`() {
        val koin = startGraph(DEBUG_FLAGS)
        val repository = koin.get<IMedicationRepository>()
        try {
            assertSame(repository, koin.get<IMedicationCatalog>())
            assertSame(repository, koin.get<IMedicationCourses>())
            assertSame(repository, koin.get<IMedicationTakenLogs>())
        } finally {
            koin.get<DiaryDatabase>().close()
        }
    }

    @Test
    fun `a debug build wraps the driver in the sql log and a release build does not`() {
        assertEquals(listOf(true, false), listOf(DEBUG_FLAGS, BuildFlags.PRODUCTION).map { flags -> roomSqlLogged(flags) })
    }

    private fun roomSqlLogged(flags: BuildFlags): Boolean {
        val koin = startGraph(flags)
        val db = koin.get<DiaryDatabase>()
        try {
            return recordingAppLog(debug = true) { lines ->
                runTest { db.diaryDao().getAllSymptomsOnce() }
                lines.any { it.tag == SqlQueryLog.TAG && "symptom_records" in it.message }
            }
        } finally {
            db.close()
            koin.getOrNull<CoroutineScope>()?.cancel()
            stopKoin()
        }
    }

    @Test
    fun `initKoin starts the graph once and returns the running application on a second call`() {
        val first = initKoin(androidPlatformModule(app, DEBUG_FLAGS)) { androidContext(app) }

        val second = initKoin(androidPlatformModule(app, DEBUG_FLAGS)) { androidContext(app) }

        assertSame(first, second)
        assertSame(first.koin, GlobalContext.get())
        assertNotNull(first.koin.get<IPollenRepository>())
        assertFalse(first.koin.get<BuildFlags>().useFirebaseEmulators)
    }

    @Test
    fun `no type is bound by two definitions across the shared modules`() {
        val modules = commonModules + androidPlatformModule(app, DEBUG_FLAGS)
        val bindings = modules.flatMap { it.definitions() }
            .flatMap { definition -> (listOf(definition.primaryType) + definition.secondaryTypes).map { it to definition.qualifier } }
        val duplicates = bindings.groupBy { it }.filterValues { it.size > 1 }.keys.map { (type, qualifier) -> "${type.qualifiedName} ($qualifier)" }

        assertEquals(emptyList<String>(), duplicates, "a later definition would silently override an earlier one")
    }

    @Test
    fun `each shared module verifies against the others and the platform contract`() {
        coroutineModule.verify()
        databaseModule.verify(extraTypes = listOf(DatabaseBuilderFactory::class, BuildFlags::class))
        dataModule.verify(extraTypes = listOf(HttpClientEngine::class, BuildFlags::class))
        repositoryModule.verify(
            extraTypes = listOf(
                DiaryDao::class, SymptomDao::class, MedicationDao::class, IClock::class, CoroutineScope::class, IUserProfileRepository::class,
                OpenMeteoRemoteDataSource::class,
                Function2::class,
            )
        )
        profileModule.verify(extraTypes = listOf(KeyValueStore::class))
        medicationModule.verify(extraTypes = listOf(MedicationDao::class))
    }

    @Test
    fun `the common modules together need exactly the platform contract`() {
        module { includes(commonModules) }.verify(extraTypes = PLATFORM_CONTRACT + Function2::class)
    }

    private companion object {
        val DEBUG_FLAGS = BuildFlags(debug = true, useFirebaseEmulators = false, firebaseEmulatorHost = "", firebaseDebugProduction = false)

        val PLATFORM_CONTRACT: List<KClass<*>> = listOf(
            BuildFlags::class, DatabaseBuilderFactory::class, HttpClientEngine::class, KeyValueStore::class,
            CacheFileSystem::class, CsvFilePlatform::class, InstallReplanMarker::class,
        )

        @OptIn(KoinInternalApi::class)
        fun Module.definitions(): List<BeanDefinition<*>> =
            mappings.values.map { it.beanDefinition }.distinct()
    }
}
