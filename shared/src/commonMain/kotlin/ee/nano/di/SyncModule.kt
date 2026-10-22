package ee.nano.di

import ee.nano.data.repository.EffectivenessEvidenceRepositoryImpl
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.sync.*
import ee.nano.domain.usecase.PersonRecordsReader
import ee.nano.sync.*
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
