package ee.nano.di.metro

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import ee.nano.app.BuildFlags
import ee.nano.data.repository.EffectivenessEvidenceRepositoryImpl
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.ILocalDataWipe
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IOutboxRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.DiaryRemoteWrites
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.ListenerSettlement
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.OutboxFlush
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RelationCommands
import ee.nano.domain.sync.RelationsState
import ee.nano.domain.sync.RemoteCleanupFlush
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.RemoteStamps
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.usecase.PersonRecordsReader
import ee.nano.data.local.NoBackupDirectory
import ee.nano.sync.AccountDeletionGuard
import ee.nano.sync.DeletedMarksBackup
import ee.nano.sync.DeletedMarksWriteBack
import ee.nano.sync.FirestoreMissingMarksWriter
import ee.nano.sync.AccountDeletionMarker
import ee.nano.sync.FirebaseProviderImpl
import ee.nano.sync.FirestoreDependentAdoption
import ee.nano.sync.IFirebaseProvider
import ee.nano.sync.IdentitySwitchTidyUp
import ee.nano.sync.TidyUpQueues
import ee.nano.sync.InstallRecord
import ee.nano.sync.LocalPersonCopyRemoval
import ee.nano.sync.OUTBOX_CHECKED_MARKER
import ee.nano.sync.OutboxFlusher
import ee.nano.sync.PendingRemoteCleanupFlusher
import ee.nano.sync.RemoteWriteOrder
import ee.nano.sync.RestoredQueueCheck
import ee.nano.sync.SyncReadinessSource
import ee.nano.sync.SyncService
import ee.nano.sync.SystemNotificationPlatform
import ee.nano.sync.TOMBSTONES_CHECKED_MARKER
import ee.nano.notification.ReminderSyncInstallState
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

internal fun interface RestoredQueueChecks {
    fun forMarker(markerName: String): RestoredQueueCheck
}

@Suppress("TooManyFunctions", "LongParameterList")
@BindingContainer
@ContributesTo(AppScope::class)
internal object SyncBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun provideFirebase(flags: BuildFlags): IFirebaseProvider = FirebaseProviderImpl(flags)

    @Provides
    @SingleIn(AppScope::class)
    fun provideRemoteWriteOrder(): RemoteWriteOrder = RemoteWriteOrder()

    @Provides
    @SingleIn(AppScope::class)
    fun provideAccountDeletionGuard(directory: NoBackupDirectory): AccountDeletionGuard =
        AccountDeletionGuard(marker = AccountDeletionMarker(directory), deletedMarks = DeletedMarksBackup(directory))

    @Provides
    @SingleIn(AppScope::class)
    fun provideSyncService(
        scope: CoroutineScope,
        profileStore: ISyncProfileStore,
        medications: IMedicationRepository,
        localDataWipe: ILocalDataWipe,
        reminders: IMedicationReminderScheduler,
        firebase: IFirebaseProvider,
        installRecord: InstallRecord,
        systemNotifications: SystemNotificationPlatform,
        reminderInstallState: ReminderSyncInstallState,
        pendingCleanups: IPendingCleanupRepository,
        @Named(IO_DISPATCHER) io: CoroutineDispatcher,
        clock: IClock,
        writeOrder: RemoteWriteOrder,
        accountDeletionGuard: AccountDeletionGuard,
        outbox: IOutboxRepository,
    ): SyncService = SyncService(
        scope = scope,
        profileStore = profileStore,
        medications = medications,
        localDataWipe = localDataWipe,
        reminders = reminders,
        firebase = firebase,
        installRecord = installRecord,
        systemNotifications = systemNotifications,
        reminderInstallState = reminderInstallState,
        pendingCleanups = pendingCleanups,
        ioDispatcher = io,
        clock = clock,
        writeOrder = writeOrder,
        accountDeletionGuard = accountDeletionGuard,
        outbox = outbox,
    )

    @Provides fun bindSyncAuthState(service: SyncService): SyncAuthState = service
    @Provides fun bindOwnRemoteData(service: SyncService): OwnRemoteData = service
    @Provides fun bindLinkedChildrenData(service: SyncService): LinkedChildrenData = service
    @Provides fun bindDependentsData(service: SyncService): DependentsData = service
    @Provides fun bindLinkedParentsData(service: SyncService): LinkedParentsData = service
    @Provides fun bindListenerSettlement(service: SyncService): ListenerSettlement = service
    @Provides fun bindRelationsState(service: SyncService): RelationsState = service
    @Provides fun bindRelationCommands(service: SyncService): RelationCommands = service
    @Provides fun bindDiaryRemoteWrites(service: SyncService): DiaryRemoteWrites = service
    @Provides fun bindMedicationRemoteWrites(service: SyncService): MedicationRemoteWrites = service
    @Provides fun bindAccountCommands(service: SyncService): AccountCommands = service
    @Provides fun bindRemoteStamps(service: SyncService): RemoteStamps = service

    @Provides
    fun providePersonRecordsReader(
        diaryEntries: IDiaryEntryRepository,
        dayMarks: IDayMarkRepository,
        medications: IMedicationRepository,
        pendingCleanups: IPendingCleanupRepository,
        ownRemoteData: OwnRemoteData,
        dependentsData: DependentsData,
    ): PersonRecordsReader = PersonRecordsReader(diaryEntries, dayMarks, medications, pendingCleanups, ownRemoteData, dependentsData)

    @Provides
    fun provideSyncReadinessSource(
        syncAuth: SyncAuthState,
        linkedChildrenData: LinkedChildrenData,
        dependentsData: DependentsData,
        listenerSettlement: ListenerSettlement,
    ): SyncReadinessSource = SyncReadinessSource(syncAuth, linkedChildrenData, dependentsData, listenerSettlement)

    @Provides
    @SingleIn(AppScope::class)
    fun provideEffectivenessEvidenceRepository(
        records: PersonRecordsReader,
        symptomCatalog: ISymptomCatalogRepository,
        medicationRepository: IMedicationRepository,
        syncAuth: SyncAuthState,
        linkedChildrenData: LinkedChildrenData,
        readiness: SyncReadinessSource,
    ): IEffectivenessEvidenceRepository =
        EffectivenessEvidenceRepositoryImpl(records, symptomCatalog, medicationRepository, syncAuth, linkedChildrenData, readiness)

    @Provides
    @SingleIn(AppScope::class)
    fun provideRemoteWriteRouter(
        syncAuth: SyncAuthState,
        diaryWrites: DiaryRemoteWrites,
        medicationWrites: MedicationRemoteWrites,
        profileStore: IUserProfileRepository,
        personCache: IPersonCacheRepository,
        ownRemoteData: OwnRemoteData,
        linkedChildrenData: LinkedChildrenData,
        dependentsData: DependentsData,
        listenerSettlement: ListenerSettlement,
        remoteDeletes: RemoteDeleteQueue,
        symptomCatalog: ISymptomCatalogRepository,
        contextRepo: ISelectedContextRepository,
        clock: IClock,
    ): RemoteWriteRouter = RemoteWriteRouter(
        syncAuth = syncAuth,
        diaryWrites = diaryWrites,
        medicationWrites = medicationWrites,
        profileStore = profileStore,
        personCache = personCache,
        ownRemoteData = ownRemoteData,
        linkedChildrenData = linkedChildrenData,
        dependentsData = dependentsData,
        listenerSettlement = listenerSettlement,
        remoteDeletes = remoteDeletes,
        symptomCatalog = symptomCatalog,
        currentStationId = { contextRepo.selectedContext.value.station.id },
        clock = clock,
    )

    @Provides
    @SingleIn(AppScope::class)
    fun providePendingRemoteCleanupFlusher(
        scope: CoroutineScope,
        pendingCleanups: IPendingCleanupRepository,
        diaryEntries: IDiaryEntryRepository,
        symptomCatalog: ISymptomCatalogRepository,
        dayMarks: IDayMarkRepository,
        diaryWrites: DiaryRemoteWrites,
        medicationWrites: MedicationRemoteWrites,
        syncAuth: SyncAuthState,
        profileStore: IUserProfileRepository,
        ownRemoteData: OwnRemoteData,
        linkedChildrenData: LinkedChildrenData,
        dependentsData: DependentsData,
        stamps: RemoteStamps,
        restoreChecks: RestoredQueueChecks,
        writeOrder: RemoteWriteOrder,
        deletionGuard: AccountDeletionGuard,
        clock: IClock,
    ): PendingRemoteCleanupFlusher = PendingRemoteCleanupFlusher(
        scope = scope,
        pendingCleanups = pendingCleanups,
        diaryEntries = diaryEntries,
        symptomCatalog = symptomCatalog,
        dayMarks = dayMarks,
        diaryWrites = diaryWrites,
        medicationWrites = medicationWrites,
        syncAuth = syncAuth,
        profileStore = profileStore,
        ownRemoteData = ownRemoteData,
        linkedChildrenData = linkedChildrenData,
        dependentsData = dependentsData,
        stamps = stamps,
        restoreCheck = restoreChecks.forMarker(TOMBSTONES_CHECKED_MARKER),
        clock = clock::nowMillis,
        writeOrder = writeOrder,
        deletionGuard = deletionGuard,
    )

    @Provides fun bindRemoteCleanupFlush(flusher: PendingRemoteCleanupFlusher): RemoteCleanupFlush = flusher

    @Provides
    @SingleIn(AppScope::class)
    fun provideRemoteDeleteQueue(flusher: PendingRemoteCleanupFlusher): RemoteDeleteQueue = flusher.remoteDeletes

    @Provides
    @SingleIn(AppScope::class)
    fun provideOutboxFlusher(
        scope: CoroutineScope,
        outbox: IOutboxRepository,
        diaryEntries: IDiaryEntryRepository,
        symptomCatalog: ISymptomCatalogRepository,
        medications: IMedicationRepository,
        diaryWrites: DiaryRemoteWrites,
        medicationWrites: MedicationRemoteWrites,
        syncAuth: SyncAuthState,
        profileStore: IUserProfileRepository,
        linkedChildrenData: LinkedChildrenData,
        dependentsData: DependentsData,
        stamps: RemoteStamps,
        restoreChecks: RestoredQueueChecks,
        reminders: IMedicationReminderScheduler,
        statusQueue: RemoteDeleteQueue,
        clock: IClock,
        deletionGuard: AccountDeletionGuard,
    ): OutboxFlusher = OutboxFlusher(
        scope = scope,
        outbox = outbox,
        diaryEntries = diaryEntries,
        symptomCatalog = symptomCatalog,
        medications = medications,
        diaryWrites = diaryWrites,
        medicationWrites = medicationWrites,
        syncAuth = syncAuth,
        profileStore = profileStore,
        linkedChildrenData = linkedChildrenData,
        dependentsData = dependentsData,
        stamps = stamps,
        restoreCheck = restoreChecks.forMarker(OUTBOX_CHECKED_MARKER),
        reminders = reminders,
        statusQueue = statusQueue,
        clock = clock,
        deletionGuard = deletionGuard,
    )

    @Provides fun bindOutboxFlush(flusher: OutboxFlusher): OutboxFlush = flusher

    @Provides
    @SingleIn(AppScope::class)
    fun provideIdentitySwitchTidyUp(
        syncAuth: SyncAuthState,
        profileStore: ISyncProfileStore,
        outbox: IOutboxRepository,
        reminders: IMedicationReminderScheduler,
        localDataWipe: ILocalDataWipe,
        firebase: IFirebaseProvider,
        outboxFlush: OutboxFlush,
        accountDeletionGuard: AccountDeletionGuard,
    ): IdentitySwitchTidyUp = IdentitySwitchTidyUp(
        syncAuth = syncAuth,
        profileStore = profileStore,
        outbox = outbox,
        childCopies = LocalPersonCopyRemoval(reminders = reminders, localDataWipe = localDataWipe),
        adoption = FirestoreDependentAdoption(firebase = firebase),
        queues = TidyUpQueues(
            outboxFlush = outboxFlush,
            deletionGuard = accountDeletionGuard,
            deletedMarks = DeletedMarksWriteBack(
                accountDeletionGuard.deletedMarks,
                accountDeletionGuard,
                FirestoreMissingMarksWriter(firebase = firebase),
                profileStore::dependentsToAdopt,
            ),
        ),
    )
}
