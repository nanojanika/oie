package ee.nano.ui.diary

import androidx.compose.runtime.Composable

@Composable
internal expect fun rememberReminderPlatformChecker(): () -> ReminderPlatformStatus

@Composable
internal expect fun rememberNotificationPermissionRequester(onResult: (Boolean) -> Unit): () -> Unit

@Composable
internal expect fun rememberNotificationSettingsOpener(): () -> Unit

@Composable
internal expect fun rememberExactAlarmSettingsOpener(): () -> Unit
