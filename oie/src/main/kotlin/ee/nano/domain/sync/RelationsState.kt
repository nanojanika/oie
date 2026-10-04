package ee.nano.domain.sync

import ee.nano.domain.model.AccountDeletionRequest
import ee.nano.domain.model.RoleChangeRequest
import ee.nano.domain.model.SystemMessage
import kotlinx.coroutines.flow.StateFlow

interface RelationsState {
    val roleChangeRequests: StateFlow<List<RoleChangeRequest>>
    val accountDeletionRequests: StateFlow<List<AccountDeletionRequest>>
    val systemMessages: StateFlow<List<SystemMessage>>
    val roleChangePending: StateFlow<Boolean>
}
