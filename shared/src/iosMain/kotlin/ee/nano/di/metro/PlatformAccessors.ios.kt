package ee.nano.di.metro

import ee.nano.notification.IosMedicationReminderScheduler
import ee.nano.sync.IosBackgroundSync

internal actual interface PlatformAccessors {
    val iosReminderScheduler: IosMedicationReminderScheduler
    val iosBackgroundSync: IosBackgroundSync
}
