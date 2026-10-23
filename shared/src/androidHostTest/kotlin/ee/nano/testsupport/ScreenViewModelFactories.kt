package ee.nano.testsupport

import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.ui.settings.ProfileEditorViewModel

internal fun profileEditorViewModel(
    profiles: IUserProfileRepository = FakeUserProfileRepository(),
    contextRepo: ISelectedContextRepository = selectedContextRepository(profiles),
    sync: FakeSyncRoles = FakeSyncRoles(),
) = ProfileEditorViewModel(
    profiles = profiles,
    contextRepo = contextRepo,
    syncAuth = sync,
    ownRemoteData = sync,
    linkedParentsData = sync,
    listenerSettlement = sync,
    relationsState = sync,
    relationCommands = sync,
    accountCommands = sync,
)
