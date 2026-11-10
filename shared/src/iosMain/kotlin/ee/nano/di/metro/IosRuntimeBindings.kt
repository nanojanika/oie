package ee.nano.di.metro

import ee.nano.sync.AccountDeletionGuard
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.KeyValueStore
import ee.nano.data.local.NoBackupDirectory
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
import ee.nano.notification.InstallReplanMarker
import ee.nano.notification.IosDiaryDatabaseOpener
import ee.nano.notification.IosInstallReplanMarker
import ee.nano.notification.IosMedicationReminderScheduler
import ee.nano.notification.IosReminderSources
import ee.nano.notification.IosReminderStores
import ee.nano.notification.IosReminderSyncInstallState
import ee.nano.notification.REMINDER_FIRE_LOG_PREFS
import ee.nano.notification.ReminderSyncInstallState
import ee.nano.notification.rescheduleAfterBoot
import ee.nano.sync.InstallRecord
import ee.nano.sync.IosBackgroundSync
import ee.nano.sync.IosInstallRecord
import ee.nano.sync.IosSystemNotificationPlatform
import ee.nano.sync.OutboxFlusher
import ee.nano.sync.PendingRemoteCleanupFlusher
import ee.nano.sync.SystemNotificationPlatform
import ee.nano.sync.awaitBackgroundSyncReady
import ee.nano.sync.iosRestoredQueueCheck
import ee.nano.sync.syncBacklog
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

@Suppress("TooManyFunctions", "LongParameterList")
@BindingContainer
@ContributesTo(AppScope::class)
internal object IosRuntimeBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun provideInstallFolder(noBackup: NoBackupDirectory): IosInstallFolder = iosInstallFolder(noBackup)

    @Provides
    @SingleIn(AppScope::class)
    @Named(REMINDER_FIRE_LOG_PREFS)
    fun provideReminderFireLogPrefs(folder: IosInstallFolder): KeyValueStore = folder.fireLog

    @Provides
    @SingleIn(AppScope::class)
    fun provideInstallReplanMarker(folder: IosInstallFolder): InstallReplanMarker = IosInstallReplanMarker(folder.noBackup.path)

    @Provides
    @SingleIn(AppScope::class)
    fun provideDatabaseOpener(database: () -> DiaryDatabase, @Named(IO_DISPATCHER) io: CoroutineDispatcher): IDiaryDatabaseOpener =
        IosDiaryDatabaseOpener(database = database, io = io)

    @Provides
    @SingleIn(AppScope::class)
    fun provideMedicationReminderScheduler(
        medications: IMedicationRepository,
        personCache: IPersonCacheRepository,
        profile: IUserProfileRepository,
        opener: IDiaryDatabaseOpener,
        database: () -> DiaryDatabase,
        clock: IClock,
        scope: CoroutineScope,
        @Named(REMINDER_FIRE_LOG_PREFS) fireLog: KeyValueStore,
        deletionGuard: AccountDeletionGuard,
        folder: IosInstallFolder,
    ): IosMedicationReminderScheduler = IosMedicationReminderScheduler(
        sources = IosReminderSources(medications = medications, personCache = personCache, profile = profile, deletionGuard = deletionGuard),
        opener = opener,
        database = database,
        clock = clock,
        scope = scope,
        stores = IosReminderStores(fireLog = fireLog, planStore = folder.reminderPlan),
    )

    @Provides
    fun bindMedicationReminderScheduler(scheduler: IosMedicationReminderScheduler): IMedicationReminderScheduler = scheduler

    @Provides
    @SingleIn(AppScope::class)
    fun provideInstallRecord(folder: IosInstallFolder): InstallRecord = IosInstallRecord(folder.noBackup.path)

    @Provides
    @SingleIn(AppScope::class)
    fun provideSystemNotificationPlatform(): SystemNotificationPlatform = IosSystemNotificationPlatform()

    @Provides
    @SingleIn(AppScope::class)
    fun provideReminderSyncInstallState(marker: InstallReplanMarker): ReminderSyncInstallState =
        IosReminderSyncInstallState(marker = marker)

    @Provides
    @SingleIn(AppScope::class)
    fun provideRestoredQueueChecks(folder: IosInstallFolder): RestoredQueueChecks =
        RestoredQueueChecks { markerName -> iosRestoredQueueCheck(folder.noBackup.path, markerName) }

    @Provides
    @SingleIn(AppScope::class)
    fun provideBackgroundSync(
        scope: CoroutineScope,
        syncAuth: SyncAuthState,
        children: LinkedChildrenData,
        dependents: DependentsData,
        profileStore: IUserProfileRepository,
        outbox: IOutboxRepository,
        pendingCleanups: IPendingCleanupRepository,
        outboxFlusher: OutboxFlusher,
        cleanupFlusher: PendingRemoteCleanupFlusher,
        scheduler: IosMedicationReminderScheduler,
    ): IosBackgroundSync = IosBackgroundSync(
        scope = scope,
        backlog = syncBacklog(syncAuth = syncAuth, profileStore = profileStore, outbox = outbox, pendingCleanups = pendingCleanups),
        drains = listOf(outboxFlusher, cleanupFlusher),
        awaitReady = { awaitBackgroundSyncReady(syncAuth, children, dependents) },
        reminders = IosBackgroundSync.Reminders(
            planned = { scheduler.hasPlannedReminders() },
            replan = { rescheduleAfterBoot() },
        ),
    )
}
