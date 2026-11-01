package ee.nano.notification

import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.SyncAuthState

internal object ReminderSyncRoles {
    val auth: SyncAuthState? get() = ReminderRoleBindings.syncRoles?.auth
    val linkedChildren: LinkedChildrenData? get() = ReminderRoleBindings.syncRoles?.linkedChildren
    val medicationWrites: MedicationRemoteWrites? get() = ReminderRoleBindings.syncRoles?.medicationWrites
    val remoteDeletes: RemoteDeleteQueue? get() = ReminderRoleBindings.syncRoles?.remoteDeletes
    val account: AccountCommands? get() = ReminderRoleBindings.syncRoles?.account
}

