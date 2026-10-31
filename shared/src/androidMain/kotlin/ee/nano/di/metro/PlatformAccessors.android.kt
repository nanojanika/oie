package ee.nano.di.metro

import ee.nano.notification.MedicationReminderScheduler
import ee.nano.sync.SyncBacklogScheduler
import ee.nano.sync.SyncWorkerFactory

internal actual interface PlatformAccessors {
    val androidReminderScheduler: MedicationReminderScheduler
    val syncWorkerFactory: SyncWorkerFactory
    val syncBacklogScheduler: SyncBacklogScheduler
}
