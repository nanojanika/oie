package ee.nano.testsupport

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.ListenerSettlement
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.RemoteStamps
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.model.ServerCopy
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.sync.SyncedCollection
import ee.nano.domain.usecase.LoadMeasuredPollenUseCase
import ee.nano.domain.usecase.UpdateMeasuredDateUseCase
import ee.nano.notification.ReminderSyncInstallState
import ee.nano.sync.AccountDeletionGuard
import ee.nano.sync.IFirebaseProvider
import ee.nano.sync.InstallRecord
import ee.nano.sync.RemoteWriteOrder
import ee.nano.sync.PendingRemoteCleanupFlusher
import ee.nano.sync.SyncService
import ee.nano.sync.SyncViewModel
import ee.nano.sync.SystemNotificationPlatform
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.coroutines.ContinuationInterceptor

@Suppress("UNUSED_PARAMETER")
internal fun syncService(
    context: Context,
    scope: CoroutineScope,
    profileStore: UserProfileStore,
    medications: IMedicationRepository = FakeMedicationRepository(),
    localDataWipe: ILocalDataWipe = FakeLocalDataWipe(),
    reminders: IMedicationReminderScheduler = FakeMedicationReminderScheduler(),
    firebase: IFirebaseProvider = FakeFirebaseProvider(),
    pendingCleanups: IPendingCleanupRepository = FakePendingCleanupRepository(),
    ioDispatcher: CoroutineDispatcher = scope.coroutineContext[ContinuationInterceptor] as? CoroutineDispatcher
        ?: Dispatchers.Unconfined,
    writeOrder: RemoteWriteOrder = RemoteWriteOrder(),
    installRecord: InstallRecord = TestInstallRecord(),
    clock: IClock = DefaultClock(),
    accountDeletionGuard: AccountDeletionGuard = AccountDeletionGuard(),
    outbox: IOutboxRepository = FakeOutboxRepository(),
) = SyncService(
    scope = scope,
    profileStore = profileStore,
    medications = medications,
    localDataWipe = localDataWipe,
    reminders = reminders,
    firebase = firebase,
    installRecord = installRecord,
    systemNotifications = object : SystemNotificationPlatform {
        override fun show(id: Int, title: String, body: String, tag: String?) = true
    },
    reminderInstallState = object : ReminderSyncInstallState {
        override fun isFirstStartForReminders() = false
        override fun exactAlarmGrantWasRevoked() = false
        override fun markReminderReplanDone() = Unit
    },
    pendingCleanups = pendingCleanups,
    ioDispatcher = ioDispatcher,
    clock = clock,
    writeOrder = writeOrder,
    accountDeletionGuard = accountDeletionGuard,
    outbox = outbox,
)

internal class TestInstallRecord(
    override val installId: String = "test-install",
    var registration: String? = null,
) : InstallRecord {
    override fun registeredOn() = registration
    override fun markRegistered(value: String) { registration = value }
}

internal fun <R> remoteWriteRouter(
    sync: R,
    profileStore: IUserProfileRepository,
    personCache: IPersonCacheRepository = FakePersonCacheRepository(profileStore),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    currentStationId: () -> Int = { profileStore.getSelectedStation().id },
    remoteDeletes: RemoteDeleteQueue = remoteCleanupFlusher(sync, profileStore, scope = virtualTimeAppScope()).remoteDeletes,
    clock: IClock = DefaultClock(),
): RemoteWriteRouter where R : SyncAuthState, R : OwnRemoteData, R : LinkedChildrenData, R : DependentsData,
      R : ListenerSettlement, R : DiaryRemoteWrites, R : MedicationRemoteWrites = RemoteWriteRouter(
    syncAuth = sync,
    diaryWrites = sync,
    medicationWrites = sync,
    profileStore = profileStore,
    personCache = personCache,
    ownRemoteData = sync,
    linkedChildrenData = sync,
    dependentsData = sync,
    listenerSettlement = sync,
    remoteDeletes = remoteDeletes,
    symptomCatalog = symptomCatalog,
    currentStationId = currentStationId,
    clock = clock,
)

internal fun <R> remoteCleanupFlusher(
    sync: R,
    profileStore: IUserProfileRepository,
    pendingCleanups: IPendingCleanupRepository = FakePendingCleanupRepository(),
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    clock: () -> Long = System::currentTimeMillis,
    writeOrder: RemoteWriteOrder = RemoteWriteOrder(),
): PendingRemoteCleanupFlusher where R : SyncAuthState, R : OwnRemoteData, R : LinkedChildrenData,
      R : DependentsData, R : DiaryRemoteWrites, R : MedicationRemoteWrites =
    PendingRemoteCleanupFlusher(
        scope = scope,
        pendingCleanups = pendingCleanups,
        diaryEntries = diaryEntries,
        symptomCatalog = symptomCatalog,
        dayMarks = dayMarks,
        diaryWrites = sync,
        medicationWrites = sync,
        syncAuth = sync,
        profileStore = profileStore,
        ownRemoteData = sync,
        linkedChildrenData = sync,
        dependentsData = sync,
        stamps = NoServerReads,
        restoreCheck = closedRestoreCheck(),
        clock = clock,
        writeOrder = writeOrder,
        deletionGuard = AccountDeletionGuard(),
    )

private object NoServerReads : RemoteStamps {
    override suspend fun serverUpdatedAt(uid: String, collection: SyncedCollection, id: Long): Long? =
        error("no server read on a checked install")

    override suspend fun serverCopy(uid: String, collection: SyncedCollection, id: Long): ServerCopy? =
        error("no server read on a checked install")
}

internal fun <R> syncViewModel(
    profileStore: IUserProfileRepository,
    personCache: IPersonCacheRepository,
    diaryEntries: IDiaryEntryRepository = FakeDiaryEntryRepository(),
    symptomCatalog: ISymptomCatalogRepository = FakeSymptomCatalogRepository(),
    dayMarks: IDayMarkRepository = FakeDayMarkRepository(),
    pendingCleanups: IPendingCleanupRepository = FakePendingCleanupRepository(),
    contextRepo: ISelectedContextRepository,
    sync: R,
    pollenRepository: IPollenRepository = FakePollenRepository(emptyList()),
    clock: IClock = DefaultClock(),
    savedState: SavedStateHandle = SavedStateHandle(),
): SyncViewModel where R : SyncAuthState, R : OwnRemoteData, R : LinkedChildrenData, R : DependentsData, R : LinkedParentsData,
      R : ListenerSettlement, R : DiaryRemoteWrites, R : MedicationRemoteWrites = remoteCleanupFlusher(
    sync,
    profileStore,
    pendingCleanups,
    diaryEntries,
    symptomCatalog,
    dayMarks
).also { it.start() }.let { flusher ->
    SyncViewModel(
        profileStore = profileStore,
        personCache = personCache,
        symptomCatalog = symptomCatalog,
        contextRepo = contextRepo,
        syncAuth = sync,
        ownRemoteData = sync,
        linkedChildrenData = sync,
        dependentsData = sync,
        linkedParentsData = sync,
        listenerSettlement = sync,
        diaryWrites = sync,
        writes = remoteWriteRouter(sync, profileStore, personCache, symptomCatalog, { contextRepo.selectedContext.value.station.id }, flusher.remoteDeletes),
        updateMeasuredDate = UpdateMeasuredDateUseCase(contextRepo),
        loadMeasured = LoadMeasuredPollenUseCase(pollenRepository) { DateUtils.today(clock) },
        clock = clock,
        savedState = savedState,
    )
}
