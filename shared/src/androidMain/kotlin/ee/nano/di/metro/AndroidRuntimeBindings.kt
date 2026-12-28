package ee.nano.di.metro

import android.content.Context
import androidx.work.WorkManager
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import ee.nano.domain.repository.IDiaryDatabaseOpener
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.SyncAuthState
import ee.nano.notification.AndroidReminderSyncInstallState
import ee.nano.notification.DiaryDatabaseOpenerImpl
import ee.nano.notification.InstallReplanMarker
import ee.nano.notification.MedicationReminderScheduler
import ee.nano.notification.ReminderSyncInstallState
import ee.nano.sync.AccountDeletionGuard
import ee.nano.sync.AndroidSystemNotificationPlatform
import ee.nano.sync.InstallRecord
import ee.nano.sync.NoBackupInstallRecord
import ee.nano.sync.RestoredQueueCheck
import ee.nano.sync.firstInstallTime
import ee.nano.sync.OutboxFlusher
import ee.nano.sync.PendingRemoteCleanupFlusher
import ee.nano.sync.SyncBacklogScheduler
import ee.nano.sync.SyncWorkerFactory
import ee.nano.sync.SystemNotificationPlatform
import ee.nano.sync.awaitSyncReady
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import java.io.File

@Suppress("TooManyFunctions", "LongParameterList")
@BindingContainer
@ContributesTo(AppScope::class)
internal object AndroidRuntimeBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun provideDatabaseOpener(context: Context, @Named(IO_DISPATCHER) io: CoroutineDispatcher): IDiaryDatabaseOpener =
        DiaryDatabaseOpenerImpl(context = context.applicationContext, io = io)

    @Provides
    @SingleIn(AppScope::class)
    fun provideMedicationReminderScheduler(
        context: Context,
        medications: IMedicationRepository,
        personCache: IPersonCacheRepository,
        clock: IClock,
        scope: CoroutineScope,
        deletionGuard: AccountDeletionGuard,
    ): MedicationReminderScheduler = MedicationReminderScheduler(
        context = context.applicationContext,
        medications = medications,
        personCache = personCache,
        clock = clock,
        scope = scope,
        deletionGuard = deletionGuard
    )

    @Provides
    fun bindMedicationReminderScheduler(scheduler: MedicationReminderScheduler): IMedicationReminderScheduler = scheduler

    @Provides
    @SingleIn(AppScope::class)
    fun provideInstallRecord(context: Context): InstallRecord = NoBackupInstallRecord(context.applicationContext)

    @Provides
    @SingleIn(AppScope::class)
    fun provideSystemNotificationPlatform(context: Context): SystemNotificationPlatform =
        AndroidSystemNotificationPlatform(context.applicationContext)

    @Provides
    @SingleIn(AppScope::class)
    fun provideReminderSyncInstallState(context: Context, marker: InstallReplanMarker): ReminderSyncInstallState =
        AndroidReminderSyncInstallState(context = context.applicationContext, marker = marker)

    @Provides
    @SingleIn(AppScope::class)
    fun provideRestoredQueueChecks(context: Context): RestoredQueueChecks =
        RestoredQueueChecks { markerName -> restoredQueueCheck(context.applicationContext, markerName) }

    @Provides
    @SingleIn(AppScope::class)
    fun provideSyncWorkerFactory(
        syncAuth: SyncAuthState,
        children: LinkedChildrenData,
        dependents: DependentsData,
        scheduler: SyncBacklogScheduler,
        outboxFlusher: OutboxFlusher,
        cleanupFlusher: PendingRemoteCleanupFlusher,
    ): SyncWorkerFactory = SyncWorkerFactory(
        drains = listOf(outboxFlusher, cleanupFlusher),
        awaitReady = { awaitSyncReady(syncAuth, children, dependents) },
        stopSafetyNet = scheduler::stopPeriodic,
    )

    @Provides
    @SingleIn(AppScope::class)
    fun provideSyncBacklogScheduler(
        context: Context,
        scope: CoroutineScope,
        syncAuth: SyncAuthState,
        profileStore: IUserProfileRepository,
        outbox: IOutboxRepository,
        pendingCleanups: IPendingCleanupRepository,
    ): SyncBacklogScheduler {
        val appContext = context.applicationContext
        return SyncBacklogScheduler(
            scope = scope,
            syncAuth = syncAuth,
            profileStore = profileStore,
            outbox = outbox,
            pendingCleanups = pendingCleanups,
            workManager = { WorkManager.getInstance(appContext) },
        )
    }
}

private fun restoredQueueCheck(context: Context, markerName: String): RestoredQueueCheck {
    val marker = File(context.noBackupFilesDir, markerName)
    return RestoredQueueCheck(marker::exists, { marker.createNewFile() }, { firstInstallTime(context) })
}
