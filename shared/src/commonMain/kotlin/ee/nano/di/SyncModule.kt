package ee.nano.di

import ee.nano.data.repository.EffectivenessEvidenceRepositoryImpl
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.ISelectedContextRepository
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
import ee.nano.sync.FirebaseProviderImpl
import ee.nano.sync.FirestoreDependentAdoption
import ee.nano.sync.IFirebaseProvider
import ee.nano.sync.IdentitySwitchTidyUp
import ee.nano.sync.LocalPersonCopyRemoval
import ee.nano.sync.OUTBOX_CHECKED_MARKER
import ee.nano.sync.OutboxFlusher
import ee.nano.sync.PendingRemoteCleanupFlusher
import ee.nano.sync.RemoteWriteOrder
import ee.nano.sync.RestoredQueueCheck
import ee.nano.sync.SyncReadinessSource
import ee.nano.sync.SyncService
import ee.nano.sync.TOMBSTONES_CHECKED_MARKER
import org.koin.core.module.Module
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.binds
import org.koin.dsl.module

internal fun syncModule(restoredQueueCheck: (markerName: String) -> RestoredQueueCheck): Module = module {
    singleOf(::FirebaseProviderImpl) { bind<IFirebaseProvider>() }
    single { RemoteWriteOrder() }
    single {
        SyncService(
            scope = get(),
            profileStore = get(),
            medications = get(),
            localDataWipe = get(),
            reminders = get(),
            firebase = get(),
            installRecord = get(),
            systemNotifications = get(),
            reminderInstallState = get(),
            pendingCleanups = get(),
            ioDispatcher = get(IO_DISPATCHER),
            clock = get(),
            writeOrder = get(),
        )
    } binds arrayOf(
        SyncAuthState::class,
        OwnRemoteData::class,
        LinkedChildrenData::class,
        DependentsData::class,
        LinkedParentsData::class,
        ListenerSettlement::class,
        RelationsState::class,
        RelationCommands::class,
        DiaryRemoteWrites::class,
        MedicationRemoteWrites::class,
        AccountCommands::class,
        RemoteStamps::class,
    )

    factoryOf(::PersonRecordsReader)
    factoryOf(::SyncReadinessSource)
    singleOf(::EffectivenessEvidenceRepositoryImpl) { bind<IEffectivenessEvidenceRepository>() }

    single {
        val contextRepo = get<ISelectedContextRepository>()
        RemoteWriteRouter(
            syncAuth = get(),
            diaryWrites = get(),
            medicationWrites = get(),
            profileStore = get(),
            personCache = get(),
            ownRemoteData = get(),
            linkedChildrenData = get(),
            dependentsData = get(),
            listenerSettlement = get(),
            remoteDeletes = get(),
            symptomCatalog = get(),
            currentStationId = { contextRepo.selectedContext.value.station.id },
            clock = get(),
        )
    }

    single {
        PendingRemoteCleanupFlusher(
            scope = get(),
            pendingCleanups = get(),
            diaryEntries = get(),
            symptomCatalog = get(),
            dayMarks = get(),
            diaryWrites = get(),
            medicationWrites = get(),
            syncAuth = get(),
            profileStore = get(),
            ownRemoteData = get(),
            linkedChildrenData = get(),
            dependentsData = get(),
            stamps = get(),
            restoreCheck = restoredQueueCheck(TOMBSTONES_CHECKED_MARKER),
            writeOrder = get(),
        )
    } bind RemoteCleanupFlush::class
    single<RemoteDeleteQueue> { get<PendingRemoteCleanupFlusher>().remoteDeletes }

    single {
        OutboxFlusher(
            scope = get(),
            outbox = get(),
            diaryEntries = get(),
            symptomCatalog = get(),
            medications = get(),
            diaryWrites = get(),
            medicationWrites = get(),
            syncAuth = get(),
            profileStore = get(),
            linkedChildrenData = get(),
            dependentsData = get(),
            stamps = get(),
            restoreCheck = restoredQueueCheck(OUTBOX_CHECKED_MARKER),
            reminders = get(),
            statusQueue = get(),
            clock = get(),
        )
    } bind OutboxFlush::class

    single {
        IdentitySwitchTidyUp(
            syncAuth = get(),
            profileStore = get(),
            outbox = get(),
            childCopies = LocalPersonCopyRemoval(reminders = get(), localDataWipe = get()),
            adoption = FirestoreDependentAdoption(firebase = get()),
            outboxFlush = get(),
        )
    }
}
