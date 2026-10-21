package ee.nano.testsupport

import android.content.Context
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RemoteStamps
import ee.nano.domain.model.ServerCopy
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.sync.SyncedCollection
import ee.nano.notification.ReminderSyncInstallState
import ee.nano.sync.IFirebaseProvider
import ee.nano.sync.InstallRecord
import ee.nano.sync.RemoteWriteOrder
import ee.nano.sync.PendingRemoteCleanupFlusher
import ee.nano.sync.SyncService
import ee.nano.sync.SystemNotificationPlatform
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
)

internal class TestInstallRecord(
    override val installId: String = "test-install",
    var registration: String? = null,
) : InstallRecord {
    override fun registeredOn() = registration
    override fun markRegistered(value: String) { registration = value }
}

internal fun <R> remoteCleanupFlusher(
    sync: R,
    profileStore: IUserProfileRepository,
    pendingCleanups: IPendingCleanupRepository = FakePendingCleanupRepository(),
    scope: CoroutineScope,
    clock: () -> Long = System::currentTimeMillis,
    writeOrder: RemoteWriteOrder = RemoteWriteOrder(),
): PendingRemoteCleanupFlusher where R : SyncAuthState, R : OwnRemoteData, R : LinkedChildrenData,
        R : DependentsData, R : DiaryRemoteWrites, R : MedicationRemoteWrites =
    PendingRemoteCleanupFlusher(
        scope = scope,
        pendingCleanups = pendingCleanups,
        diaryEntries = FakeDiaryEntryRepository(),
        symptomCatalog = FakeSymptomCatalogRepository(),
        dayMarks = FakeDayMarkRepository(),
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
    )

private object NoServerReads : RemoteStamps {
    override suspend fun serverUpdatedAt(uid: String, collection: SyncedCollection, id: Long): Long? =
        error("no server read on a checked install")

    override suspend fun serverCopy(uid: String, collection: SyncedCollection, id: Long): ServerCopy? =
        error("no server read on a checked install")
}
