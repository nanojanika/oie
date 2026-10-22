package ee.nano.app

import android.content.Intent
import ee.nano.notification.MedicationReminderReceiver
import ee.nano.sync.SystemNotificationContract
import ee.nano.ui.navigation.LaunchNavigation

private val launchNavigationExtras = listOf(
    MedicationReminderReceiver.EXTRA_GOTO_DIARY_MED,
    MedicationReminderReceiver.EXTRA_TARGET_UID,
    MedicationReminderReceiver.EXTRA_ENTRY_ID,
    MedicationReminderReceiver.EXTRA_ENTRY_ID_IS_REMOTE,
    SystemNotificationContract.EXTRA_OPEN_SETTINGS
)

internal fun launchNavigationOf(intent: Intent): LaunchNavigation? = when {
    intent.getBooleanExtra(MedicationReminderReceiver.EXTRA_GOTO_DIARY_MED, false) ->
        LaunchNavigation.DiaryMedication(
            targetUid = intent.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_UID),
            entryId   = intent.getLongExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, -1L),
            entryIdIsRemote = intent.getBooleanExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID_IS_REMOTE, false)
        )
    intent.getBooleanExtra(SystemNotificationContract.EXTRA_OPEN_SETTINGS, false) -> LaunchNavigation.Settings
    else -> null
}

internal fun removeLaunchNavigation(intent: Intent) {
    launchNavigationExtras.forEach(intent::removeExtra)
}
