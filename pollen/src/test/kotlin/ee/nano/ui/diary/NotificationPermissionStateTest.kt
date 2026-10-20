package ee.nano.ui.diary

import androidx.compose.runtime.mutableStateOf
import ee.nano.ui.diary.NotificationPermissionStatus.DENIED
import ee.nano.ui.diary.NotificationPermissionStatus.GRANTED
import ee.nano.ui.diary.NotificationPermissionStatus.PERMANENTLY_DENIED
import ee.nano.ui.diary.NotificationPermissionStatus.SHOW_RATIONALE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPermissionStateTest {

    @Test
    fun `the status follows granted, rationale and asked-before in that order`() {
        assertEquals(GRANTED, notificationPermissionStatus(granted = true, askedBefore = true, showRationale = true))
        assertEquals(SHOW_RATIONALE, notificationPermissionStatus(granted = false, askedBefore = false, showRationale = true))
        assertEquals(SHOW_RATIONALE, notificationPermissionStatus(granted = false, askedBefore = true, showRationale = true))
        assertEquals(PERMANENTLY_DENIED, notificationPermissionStatus(granted = false, askedBefore = true, showRationale = false))
        assertEquals(DENIED, notificationPermissionStatus(granted = false, askedBefore = false, showRationale = false))
    }

    @Test
    fun `turning the switch on asks, explains or turns on`() {
        assertEquals(ReminderSwitchOnAction.TURN_ON, reminderSwitchOnAction(GRANTED))
        assertEquals(ReminderSwitchOnAction.REQUEST_PERMISSION, reminderSwitchOnAction(DENIED))
        assertEquals(ReminderSwitchOnAction.SHOW_RATIONALE, reminderSwitchOnAction(SHOW_RATIONALE))
        assertEquals(ReminderSwitchOnAction.TURN_ON, reminderSwitchOnAction(PERMANENTLY_DENIED))
    }

    @Test
    fun `the notifications-off row shows for an on reminder or after a permanent denial`() {
        assertTrue(showNotificationsOffRow(reminderOn = true, status = GRANTED, notificationsAvailable = false))
        assertTrue(showNotificationsOffRow(reminderOn = false, status = PERMANENTLY_DENIED, notificationsAvailable = false))
        assertFalse(showNotificationsOffRow(reminderOn = false, status = DENIED, notificationsAvailable = false))
        assertFalse(showNotificationsOffRow(reminderOn = true, status = GRANTED, notificationsAvailable = true))
    }

    @Test
    fun `the exact-alarm hint shows only for an on reminder without the grant`() {
        assertTrue(showExactAlarmHint(reminderOn = true, exactAlarmsAllowed = false))
        assertFalse(showExactAlarmHint(reminderOn = false, exactAlarmsAllowed = false))
        assertFalse(showExactAlarmHint(reminderOn = true, exactAlarmsAllowed = true))
    }

    @Test
    fun `the notifications-off row asks in the app while Android still can`() {
        assertEquals(ReminderSwitchOnAction.REQUEST_PERMISSION, notificationsOffRowAction(DENIED))
        assertEquals(ReminderSwitchOnAction.SHOW_RATIONALE, notificationsOffRowAction(SHOW_RATIONALE))
        assertNull(notificationsOffRowAction(PERMANENTLY_DENIED))
        assertNull(notificationsOffRowAction(GRANTED))
    }

    @Test
    fun `a first refusal leaves the switch off and explains next time`() {
        var platform = status(granted = false)
        val asked = mutableStateOf(false)
        val state = NotificationPermissionState(asked) { platform }
        assertEquals(DENIED, state.status)

        state.beforeRequest()
        platform = status(granted = false, showRationale = true)
        assertFalse(state.onRequestResult(granted = false))

        assertTrue(asked.value)
        assertEquals(SHOW_RATIONALE, state.status)
    }

    @Test
    fun `a refusal after the rationale is permanent and leaves the switch off`() {
        var platform = status(granted = false, showRationale = true)
        val state = NotificationPermissionState(mutableStateOf(true)) { platform }

        state.beforeRequest()
        platform = status(granted = false)
        assertFalse(state.onRequestResult(granted = false))

        assertEquals(PERMANENTLY_DENIED, state.status)
    }

    @Test
    fun `a dialog-less refusal of a fresh editor turns the reminder on as permanently denied`() {
        val platform = status(granted = false)
        val state = NotificationPermissionState(mutableStateOf(false)) { platform }

        state.beforeRequest()
        assertTrue(state.onRequestResult(granted = false))

        assertEquals(PERMANENTLY_DENIED, state.status)
    }

    @Test
    fun `a grant turns the reminder on and refresh reads the platform again`() {
        var platform = status(granted = false)
        val state = NotificationPermissionState(mutableStateOf(false)) { platform }

        state.beforeRequest()
        platform = status(granted = true)
        assertTrue(state.onRequestResult(granted = true))
        assertEquals(GRANTED, state.status)

        platform = status(granted = false)
        state.refresh()
        assertEquals(PERMANENTLY_DENIED, state.status)
    }

    private fun status(granted: Boolean, showRationale: Boolean = false) = ReminderPlatformStatus(
        permissionGranted = granted,
        showRationale = showRationale,
        notificationsAvailable = granted,
        exactAlarmsAllowed = true
    )
}
