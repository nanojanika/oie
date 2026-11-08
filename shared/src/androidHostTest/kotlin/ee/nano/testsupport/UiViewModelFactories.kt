package ee.nano.testsupport

import ee.nano.data.repository.StudyVariantRepositoryImpl
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.IStudyVariantRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.RelationCommands
import ee.nano.domain.sync.RelationsState
import ee.nano.domain.sync.SyncAuthState
import ee.nano.ui.navigation.AppViewModel
import ee.nano.ui.settings.SettingsViewModel
import ee.nano.util.DefaultClock
import ee.nano.util.IClock

internal fun appViewModel(
    profiles: IUserProfileRepository = FakeUserProfileRepository(),
    sync: FakeSyncRoles = FakeSyncRoles(),
    clock: IClock = DefaultClock(),
    studyVariants: IStudyVariantRepository = StudyVariantRepositoryImpl(FakeKeyValueStore(), switchable = true),
) = AppViewModel(
    profiles = profiles,
    relationsState = sync,
    relationCommands = sync,
    accountCommands = sync,
    clock = clock,
    studyVariants = studyVariants,
)

internal fun <R> settingsViewModel(
    profiles: IUserProfileRepository = FakeUserProfileRepository(),
    contextRepo: ISelectedContextRepository = selectedContextRepository(profiles),
    sync: R,
    studyVariants: IStudyVariantRepository = StudyVariantRepositoryImpl(FakeKeyValueStore(), switchable = true),
) where R : SyncAuthState, R : LinkedChildrenData, R : LinkedParentsData, R : DependentsData,
        R : RelationsState, R : RelationCommands, R : AccountCommands = SettingsViewModel(
    profiles = profiles,
    contextRepo = contextRepo,
    syncAuth = sync,
    linkedChildrenData = sync,
    linkedParentsData = sync,
    dependentsData = sync,
    relationsState = sync,
    relationCommands = sync,
    accountCommands = sync,
    studyVariants = studyVariants,
)
