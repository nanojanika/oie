package ee.nano.ui.diary

import androidx.compose.runtime.Composable

@Composable
internal actual fun rememberReminderPlatformChecker(): () -> ReminderPlatformStatus = {
    ReminderPlatformStatus(true, false, true, true)
}

@Composable
internal actual fun rememberNotificationPermissionRequester(onResult: (Boolean) -> Unit): () -> Unit = { onResult(true) }

@Composable
internal actual fun rememberNotificationSettingsOpener(): () -> Unit = {}

@Composable
internal actual fun rememberExactAlarmSettingsOpener(): () -> Unit = {}
