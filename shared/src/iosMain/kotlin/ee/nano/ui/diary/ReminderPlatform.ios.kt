package ee.nano.ui.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.notification.IosNotificationAuthorization

@Composable
internal actual fun rememberReminderPlatformChecker(): () -> ReminderPlatformStatus {
    val status by IosNotificationAuthorization.status.collectAsStateWithLifecycle()
    return remember(status) {
        {
            IosNotificationAuthorization.refresh()
            reminderPlatformStatus(IosNotificationAuthorization.status.value)
        }
    }
}

internal fun reminderPlatformStatus(authorizationStatus: Long): ReminderPlatformStatus {
    val granted = IosNotificationAuthorization.isGranted(authorizationStatus)
    return ReminderPlatformStatus(
        permissionGranted = granted,
        showRationale = false,
        notificationsAvailable = granted,
        exactAlarmsAllowed = true,
    )
}

@Composable
internal actual fun rememberNotificationPermissionRequester(onResult: (Boolean) -> Unit): () -> Unit {
    val currentOnResult by rememberUpdatedState(onResult)
    return remember { { IosNotificationAuthorization.request { granted -> currentOnResult(granted) } } }
}

@Composable
internal actual fun rememberNotificationSettingsOpener(): () -> Unit = remember { { IosNotificationAuthorization.openSettings() } }

@Composable
internal actual fun rememberExactAlarmSettingsOpener(): () -> Unit = remember { {} }
