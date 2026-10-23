package ee.nano.di

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.FirebaseApp
import ee.nano.app.BuildFlags
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.repository.IMedicationCatalog
import ee.nano.domain.repository.IMedicationCourses
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IMedicationTakenLogs
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.ListenerSettlement
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RelationCommands
import ee.nano.domain.sync.RelationsState
import ee.nano.domain.sync.OutboxFlush
import ee.nano.domain.sync.RemoteCleanupFlush
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.RemoteStamps
import ee.nano.sync.PendingRemoteCleanupFlusher
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.sync.IdentitySwitchTidyUp
import ee.nano.sync.OutboxFlusher
import ee.nano.notification.MedicationReminderScheduler
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.usecase.BuildPersonExportBlockUseCase
import ee.nano.domain.usecase.ChangeQuickMarkUseCase
import ee.nano.domain.usecase.DeleteDiaryEntryUseCase
import ee.nano.domain.usecase.DeleteMedicationCourseUseCase
import ee.nano.domain.usecase.DeleteMedicationRecordUseCase
import ee.nano.domain.usecase.DeleteTakenLogsInRangeUseCase
import ee.nano.domain.usecase.EditDayMarkUseCase
import ee.nano.domain.usecase.EditSymptomCatalogUseCase
import ee.nano.domain.usecase.DayWriteLocks
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.domain.usecase.GetMergedPollenDataUseCase
import ee.nano.domain.usecase.LoadForecastMarkOverlaysUseCase
import ee.nano.domain.usecase.LoadMeasuredPollenUseCase
import ee.nano.domain.usecase.MarkMedicationTakenUseCase
import ee.nano.domain.usecase.PersonRecordsReader
import ee.nano.domain.usecase.SaveDiaryEntryUseCase
import ee.nano.domain.usecase.SaveMedicationCourseUseCase
import ee.nano.domain.usecase.SaveMedicationRecordUseCase
import ee.nano.domain.usecase.SyncMedicationStatusesUseCase
import ee.nano.domain.usecase.ToggleDayMarkUseCase
import ee.nano.domain.usecase.UpdateMeasuredDateUseCase
import ee.nano.domain.usecase.UpdateMedicationEntryUseCase
import ee.nano.data.repository.PollenForecastRepository
import ee.nano.sync.SyncBacklogScheduler
import ee.nano.sync.SyncService
import ee.nano.sync.SyncWorkerFactory
import ee.nano.sync.SyncViewModel
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.settings.ProfileEditorViewModel
import ee.nano.ui.settings.SettingsViewModel
import ee.nano.testsupport.AppLogRule
import ee.nano.ui.analysis.AnalysisDataViewModel
import ee.nano.ui.analysis.CorrelationViewModel
import ee.nano.ui.analysis.EffectivenessTimelineViewModel
import ee.nano.ui.diary.CalendarViewModel
import ee.nano.ui.forecast.PollenForecastViewModel
import ee.nano.ui.navigation.AppViewModel
import ee.nano.ui.pollen.PollenViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.Koin
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.definition.BeanDefinition
import org.koin.core.module.Module
import org.koin.core.module.flatten
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.reflect.KClass

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class KoinGraphTest {

    @get:Rule
    val appLog = AppLogRule()

    private val app: Application = ApplicationProvider.getApplicationContext()

    private lateinit var inMemoryDb: DiaryDatabase
    private lateinit var koin: Koin
    private lateinit var syncService: SyncService
    private lateinit var appScope: CoroutineScope
    private val resolvedViewModels = mutableListOf<ViewModel>()

    private val appModules: List<Module> = runtimeModules(app)

    private val allModules: List<Module> = withIncluded(appModules)

    @Before
    fun startGraph() {
        Dispatchers.setMain(StandardTestDispatcher())
        stopKoin()
        inMemoryDb = Room.inMemoryDatabaseBuilder(app, DiaryDatabase::class.java)
            .setDriver(AndroidSQLiteDriver())
            .allowMainThreadQueries()
            .build()
        val db = inMemoryDb
        koin = startKoin {
            androidContext(app)
            modules(appModules + module { single { db } })
        }.koin
        appScope = koin.get()
        syncService = koin.get()
    }

    @After
    fun tearDown() = tearDownGraph()

    @Test
    fun `sync service resolves offline because firebase is not initialised`() {
        assertTrue("Firebase must not be initialised under Robolectric", FirebaseApp.getApps(app).isEmpty())
        assertFalse(syncService.isAvailable.value)
        assertEquals(1, appLog.count("SyncService") { it.startsWith("Firebase init failed") })
    }

    @Test
    fun `the view models registered in viewModelModule are exactly the expected ones`() {
        val registered = viewModelModule.definitions()
            .map { it.primaryType }
            .filter { ViewModel::class.java.isAssignableFrom(it.java) }
            .toSet()

        assertEquals(staleListMessage("EXPECTED_VIEW_MODELS", "viewModelModule", EXPECTED_VIEW_MODELS, registered), EXPECTED_VIEW_MODELS, registered)
    }

    @Test
    fun `the use cases registered in the modules are exactly the expected ones`() {
        val registered = allModules.flatMap { it.definitions() }
            .map { it.primaryType }
            .filter { it.java.name.startsWith("ee.nano.domain.usecase.") }
            .toSet()

        assertEquals(staleListMessage("EXPECTED_USE_CASES", "the Koin modules", EXPECTED_USE_CASES, registered), EXPECTED_USE_CASES, registered)
    }

    @Test
    fun `every definition in the real modules resolves`() {
        allModules.flatMap { it.definitions() }.forEach { definition ->
            val instance = koin.get<Any>(definition.primaryType, definition.qualifier) { parametersOf(SavedStateHandle()) }
            assertNotNull("${definition.primaryType.qualifiedName} did not resolve", instance)
            if (instance is ViewModel) resolvedViewModels += instance
        }
        val resolved = resolvedViewModels.map { it::class }.toSet()
        assertEquals(staleListMessage("EXPECTED_VIEW_MODELS", "viewModelModule", EXPECTED_VIEW_MODELS, resolved), EXPECTED_VIEW_MODELS, resolved)
    }

    @Test
    fun `no type is bound by two definitions across the app modules`() {
        val bindings = allModules.flatMap { it.definitions() }
            .flatMap { definition -> (listOf(definition.primaryType) + definition.secondaryTypes).map { it to definition.qualifier } }
        val duplicates = bindings.groupBy { it }.filterValues { it.size > 1 }.keys.map { (type, qualifier) -> "${type.qualifiedName} ($qualifier)" }

        assertEquals("a later definition would silently override an earlier one", emptyList<String>(), duplicates)
    }

    @Test
    fun `no module binds a saved state handle, which would win over the owner's own`() {
        val bound = allModules.flatMap { it.definitions() }
            .filter { definition -> SavedStateHandle::class in listOf(definition.primaryType) + definition.secondaryTypes }
            .map { it.toString() }

        assertEquals(emptyList<String>(), bound)
    }

    @Test
    fun `both profile roles are the one user profile store single`() {
        val store = koin.get<UserProfileStore>()

        assertSame(store, koin.get<IUserProfileRepository>())
        assertSame(store, koin.get<IPersonCacheRepository>())
        assertSame(store, koin.get<ISyncProfileStore>())
    }

    @Test
    fun `every medication role is the one medication repository single`() {
        val repository = koin.get<IMedicationRepository>()

        assertSame(repository, koin.get<IMedicationCatalog>())
        assertSame(repository, koin.get<IMedicationCourses>())
        assertSame(repository, koin.get<IMedicationTakenLogs>())
    }

    @Test
    fun `the reminder scheduler is one single behind its port`() {
        val scheduler = koin.get<MedicationReminderScheduler>()

        assertSame(scheduler, koin.get<IMedicationReminderScheduler>())
        assertSame(scheduler, koin.get<MedicationReminderScheduler>())
    }

    @Test
    fun `every sync role is the one sync service single`() {
        val roles: List<KClass<*>> = listOf(
            SyncAuthState::class, OwnRemoteData::class, LinkedChildrenData::class, DependentsData::class,
            LinkedParentsData::class, ListenerSettlement::class, RelationsState::class, RelationCommands::class,
            DiaryRemoteWrites::class, MedicationRemoteWrites::class, AccountCommands::class, RemoteStamps::class,
        )

        roles.forEach { role -> assertSame("${role.simpleName} is not the SyncService single", syncService, koin.get<Any>(role)) }
    }

    @Test
    fun `the remote write gate and the cleanup flusher are process singles shared by every writer`() {
        assertSame(koin.get<RemoteWriteRouter>(), koin.get<RemoteWriteRouter>())
        val flusher = koin.get<PendingRemoteCleanupFlusher>()
        assertSame(flusher, koin.get<RemoteCleanupFlush>())
        assertSame("the delete tombstones go through the flusher's queue", flusher.remoteDeletes, koin.get<RemoteDeleteQueue>())
    }

    @Test
    fun `the outbox flusher is one process single behind its port`() {
        assertSame(koin.get<OutboxFlusher>(), koin.get<OutboxFlush>())
        assertSame(koin.get<IOutboxRepository>(), koin.get<IOutboxRepository>())
    }

    @Test
    fun `the sync worker factory, the backlog scheduler and the identity-switch tidy-up resolve as process singles`() {
        assertSame(koin.get<SyncWorkerFactory>(), koin.get<SyncWorkerFactory>())
        assertSame(koin.get<SyncBacklogScheduler>(), koin.get<SyncBacklogScheduler>())
        assertSame(koin.get<IdentitySwitchTidyUp>(), koin.get<IdentitySwitchTidyUp>())
    }

    @Test
    fun `every process-wide component runs in the one application scope`() {
        val owners: List<Any> = listOf(
            syncService,
            koin.get<OutboxFlusher>(),
            koin.get<PendingRemoteCleanupFlusher>(),
            koin.get<SyncBacklogScheduler>(),
            koin.get<PollenForecastRepository>(),
            koin.get<MedicationReminderScheduler>(),
        )

        owners.forEach { owner ->
            val field = owner.javaClass.getDeclaredField("scope").apply { isAccessible = true }
            assertSame("${owner.javaClass.simpleName} has a scope of its own", appScope, field.get(owner))
        }
    }

    @Test
    fun `the settle flags reach the roles as the service's own flows`() {
        assertSame(syncService.linkedChildrenLoaded, koin.get<LinkedChildrenData>().linkedChildrenLoaded)
        assertSame(syncService.linkedParentsSettled, koin.get<LinkedParentsData>().linkedParentsSettled)
        assertSame(syncService.dependentsSettled, koin.get<DependentsData>().dependentsSettled)
        assertSame(syncService.settledListenerKeys, koin.get<ListenerSettlement>().settledListenerKeys)
    }

    @Test
    fun `tearing the graph down cancels the app scope and stops koin`() {
        val scopeJob = appScope.coroutineContext[Job]!!

        tearDownGraph()

        assertTrue(scopeJob.isCancelled)
        assertTrue(scopeJob.children.none())
        assertNull(GlobalContext.getOrNull())
    }

    private fun tearDownGraph() {
        if (::syncService.isInitialized) syncService.dispose()
        if (::appScope.isInitialized) runBlocking { appScope.coroutineContext[Job]!!.cancelAndJoin() }
        resolvedViewModels.forEach { it.viewModelScope.cancel() }
        resolvedViewModels.clear()
        stopKoin()
        if (::inMemoryDb.isInitialized) inMemoryDb.close()
        Dispatchers.resetMain()
    }

    private companion object {
        val EXPECTED_VIEW_MODELS: Set<KClass<*>> = setOf(
            PollenViewModel::class,
            PollenForecastViewModel::class,
            CalendarViewModel::class,
            AnalysisDataViewModel::class,
            CorrelationViewModel::class,
            SyncViewModel::class,
            EffectivenessTimelineViewModel::class,
            AppViewModel::class,
            SettingsViewModel::class,
            ProfileEditorViewModel::class,
            ee.nano.app.DatabaseGateViewModel::class,
        )

        val EXPECTED_USE_CASES: Set<KClass<*>> = setOf(
            BuildPersonExportBlockUseCase::class,
            ChangeQuickMarkUseCase::class,
            DayWriteLocks::class,
            DeleteDiaryEntryUseCase::class,
            DeleteMedicationCourseUseCase::class,
            DeleteMedicationRecordUseCase::class,
            DeleteTakenLogsInRangeUseCase::class,
            EditDayMarkUseCase::class,
            EditSymptomCatalogUseCase::class,
            ExportCsvUseCase::class,
            GetEffectivenessTimelineUseCase::class,
            GetMergedPollenDataUseCase::class,
            LoadForecastMarkOverlaysUseCase::class,
            LoadMeasuredPollenUseCase::class,
            MarkMedicationTakenUseCase::class,
            PersonRecordsReader::class,
            SaveDiaryEntryUseCase::class,
            SaveMedicationCourseUseCase::class,
            SaveMedicationRecordUseCase::class,
            ToggleDayMarkUseCase::class,
            SyncMedicationStatusesUseCase::class,
            UpdateMeasuredDateUseCase::class,
            UpdateMedicationEntryUseCase::class,
        )

        val FLAGS = BuildFlags.PRODUCTION

        fun runtimeModules(app: Application): List<Module> =
            commonModules + listOf(androidPlatformModule(app, FLAGS), androidRuntimeModule(app), viewModelModule)

        @OptIn(KoinInternalApi::class)
        fun withIncluded(modules: List<Module>): List<Module> = flatten(modules).toList()

        @OptIn(KoinInternalApi::class)
        fun Module.definitions(): List<BeanDefinition<*>> =
            mappings.values.map { it.beanDefinition }.distinct()

        fun staleListMessage(list: String, source: String, expected: Set<KClass<*>>, actual: Set<KClass<*>>): String {
            val added = (actual - expected).map { it.qualifiedName }
            val removed = (expected - actual).map { it.qualifiedName }
            return "update $list in KoinGraphTest together with $source; registered but not expected: $added, expected but not registered: $removed"
        }
    }
}
