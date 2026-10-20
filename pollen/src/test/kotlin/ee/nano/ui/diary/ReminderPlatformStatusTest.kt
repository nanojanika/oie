package ee.nano.ui.diary

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import ee.nano.notification.MedicationReminderReceiver
import ee.nano.testsupport.RobolectricSdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ReminderPlatformStatusTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val notificationManager get() = app.getSystemService(NotificationManager::class.java)

    @Test
    fun `granted notifications with exact alarms read as all available`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)

        val status = reminderPlatformStatus(app)

        assertTrue(status.permissionGranted)
        assertTrue(status.notificationsAvailable)
        assertTrue(status.exactAlarmsAllowed)
    }

    @Test
    fun `a missing permission, disabled notifications and no exact alarms read as such`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(notificationManager).setNotificationsEnabled(false)
        ShadowAlarmManager.setCanScheduleExactAlarms(false)

        val status = reminderPlatformStatus(app)

        assertFalse(status.permissionGranted)
        assertFalse(status.showRationale)
        assertFalse(status.notificationsAvailable)
        assertFalse(status.exactAlarmsAllowed)
    }

    @Test
    fun `a blocked reminder channel makes notifications unavailable`() {
        notificationManager.createNotificationChannel(
            NotificationChannel(MedicationReminderReceiver.CHANNEL_ID, "Reminders", NotificationManager.IMPORTANCE_NONE)
        )

        assertFalse(medicationNotificationsAvailable(app))
    }

    @Test
    fun `the settings buttons open this app's notification and exact-alarm pages`() {
        openNotificationSettings(app)
        val notifications = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, notifications.action)
        assertEquals(app.packageName, notifications.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertTrue(notifications.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)

        openExactAlarmSettings(app)
        val alarms = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, alarms.action)
        assertEquals("package:${app.packageName}", alarms.dataString)
    }

    @Test
    fun `a resume reads the platform again`() {
        var platform = ReminderPlatformStatus(
            permissionGranted = false, showRationale = false, notificationsAvailable = false, exactAlarmsAllowed = false
        )
        lateinit var state: NotificationPermissionState
        composeRule.setContent { state = rememberNotificationPermissionState { platform } }
        composeRule.waitForIdle()
        assertFalse(state.platform.notificationsAvailable)

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        platform = platform.copy(permissionGranted = true, notificationsAvailable = true, exactAlarmsAllowed = true)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()

        assertTrue(state.platform.notificationsAvailable)
        assertTrue(state.platform.exactAlarmsAllowed)
        assertEquals(NotificationPermissionStatus.GRANTED, state.status)
    }
}
