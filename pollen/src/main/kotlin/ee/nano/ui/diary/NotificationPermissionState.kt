package ee.nano.ui.diary

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

internal enum class NotificationPermissionStatus { GRANTED, DENIED, SHOW_RATIONALE, PERMANENTLY_DENIED }

internal fun notificationPermissionStatus(
    granted: Boolean,
    askedBefore: Boolean,
    showRationale: Boolean
): NotificationPermissionStatus = when {
    granted       -> NotificationPermissionStatus.GRANTED
    showRationale -> NotificationPermissionStatus.SHOW_RATIONALE
    askedBefore   -> NotificationPermissionStatus.PERMANENTLY_DENIED
    else          -> NotificationPermissionStatus.DENIED
}

internal enum class ReminderSwitchOnAction { TURN_ON, REQUEST_PERMISSION, SHOW_RATIONALE }

internal fun reminderSwitchOnAction(status: NotificationPermissionStatus): ReminderSwitchOnAction = when (status) {
    NotificationPermissionStatus.GRANTED,
    NotificationPermissionStatus.PERMANENTLY_DENIED -> ReminderSwitchOnAction.TURN_ON
    NotificationPermissionStatus.DENIED             -> ReminderSwitchOnAction.REQUEST_PERMISSION
    NotificationPermissionStatus.SHOW_RATIONALE     -> ReminderSwitchOnAction.SHOW_RATIONALE
}

internal data class ReminderPlatformStatus(
    val permissionGranted: Boolean,
    val showRationale: Boolean,
    val notificationsAvailable: Boolean,
    val exactAlarmsAllowed: Boolean
)

internal fun showNotificationsOffRow(
    reminderOn: Boolean,
    status: NotificationPermissionStatus,
    notificationsAvailable: Boolean
): Boolean = !notificationsAvailable && (reminderOn || status == NotificationPermissionStatus.PERMANENTLY_DENIED)

internal fun showExactAlarmHint(reminderOn: Boolean, exactAlarmsAllowed: Boolean): Boolean =
    reminderOn && !exactAlarmsAllowed

internal fun notificationsOffRowAction(status: NotificationPermissionStatus): ReminderSwitchOnAction? = when (status) {
    NotificationPermissionStatus.DENIED         -> ReminderSwitchOnAction.REQUEST_PERMISSION
    NotificationPermissionStatus.SHOW_RATIONALE -> ReminderSwitchOnAction.SHOW_RATIONALE
    NotificationPermissionStatus.GRANTED,
    NotificationPermissionStatus.PERMANENTLY_DENIED -> null
}

@Stable
internal class NotificationPermissionState(
    private val askedBefore: MutableState<Boolean>,
    private val rationaleBeforeRequest: MutableState<Boolean> = mutableStateOf(false),
    private val check: () -> ReminderPlatformStatus
) {
    var platform by mutableStateOf(check())
        private set

    val status: NotificationPermissionStatus
        get() = notificationPermissionStatus(platform.permissionGranted, askedBefore.value, platform.showRationale)

    fun refresh() {
        platform = check()
    }

    fun beforeRequest() {
        refresh()
        rationaleBeforeRequest.value = platform.showRationale
    }

    fun onRequestResult(granted: Boolean): Boolean {
        askedBefore.value = true
        refresh()
        return granted || (!rationaleBeforeRequest.value && status == NotificationPermissionStatus.PERMANENTLY_DENIED)
    }
}

@Composable
internal fun rememberNotificationPermissionState(
    check: (Context) -> ReminderPlatformStatus = ::reminderPlatformStatus
): NotificationPermissionState {
    val context = LocalContext.current
    val askedBefore = rememberSaveable { mutableStateOf(false) }
    val rationaleBeforeRequest = rememberSaveable { mutableStateOf(false) }
    val state = remember(context) { NotificationPermissionState(askedBefore, rationaleBeforeRequest) { check(context) } }
    LifecycleResumeEffect(state) {
        state.refresh()
        onPauseOrDispose { }
    }
    return state
}
