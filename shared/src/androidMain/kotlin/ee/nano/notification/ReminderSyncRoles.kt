package ee.nano.notification

import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.RemoteDeleteQueue
import ee.nano.domain.sync.SyncAuthState
import org.koin.core.component.KoinComponent

internal object ReminderSyncRoles : KoinComponent {
    val auth: SyncAuthState? get() = resolveOrNull()
    val linkedChildren: LinkedChildrenData? get() = resolveOrNull()
    val medicationWrites: MedicationRemoteWrites? get() = resolveOrNull()
    val remoteDeletes: RemoteDeleteQueue? get() = resolveOrNull()
    val account: AccountCommands? get() = resolveOrNull()

    private inline fun <reified T : Any> resolveOrNull(): T? =
        runCatching { getKoin() }.getOrNull()?.getOrNull<T>()
}

