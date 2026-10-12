package ee.nano.ui.diary

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ReminderSectionPermissionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var requests = 0
    private var rationales = 0
    private var notificationSettings = 0
    private var alarmSettings = 0

    private fun text(key: String) = AppStrings.get(key, AppLanguage.EN)

    private fun section(
        granted: Boolean = true,
        showRationale: Boolean = false,
        askedBefore: Boolean = false,
        notificationsAvailable: Boolean = granted,
        exactAlarmsAllowed: Boolean = true,
        reminderOn: Boolean = false
    ) {
        val platform = ReminderPlatformStatus(granted, showRationale, notificationsAvailable, exactAlarmsAllowed)
        val permission = NotificationPermissionState(mutableStateOf(askedBefore)) { platform }
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    Column {
                        val state = rememberMedicationPickerState(emptyList())
                        LaunchedEffect(Unit) { if (reminderOn) state.reminderEnabled.value = true }
                        ReminderSection(
                            state                      = state,
                            permission                 = permission,
                            onRequestPermission        = { requests++ },
                            onShowRationale            = { rationales++ },
                            onOpenNotificationSettings = { notificationSettings++ },
                            onOpenAlarmSettings        = { alarmSettings++ }
                        )
                    }
                }
            }
        }
    }

    private fun switch() = composeRule.onNode(isToggleable())

    @Test
    fun `granted turns the reminder on with no permission row`() {
        section(granted = true)

        switch().performClick()

        switch().assertIsOn()
        composeRule.onNodeWithText(text("med.picker.open_notification_settings")).assertDoesNotExist()
        assertEquals(0, requests)
    }

    @Test
    fun `never asked requests the permission and leaves the switch off`() {
        section(granted = false)

        switch().performClick()

        assertEquals(1, requests)
        assertEquals(0, rationales)
        switch().assertIsOff()
        composeRule.onNodeWithText(text("med.picker.open_notification_settings")).assertDoesNotExist()
    }

    @Test
    fun `a rationale state explains before asking`() {
        section(granted = false, showRationale = true)

        switch().performClick()

        assertEquals(1, rationales)
        assertEquals(0, requests)
        switch().assertIsOff()
    }

    @Test
    fun `a permanent denial shows the settings row and still turns the reminder on`() {
        section(granted = false, askedBefore = true)
        composeRule.onNodeWithText(text("med.picker.notifications_off")).assertExists()

        switch().performClick()

        switch().assertIsOn()
        assertEquals(0, requests)
        composeRule.onNodeWithText(text("med.picker.open_notification_settings")).performClick()
        assertEquals(1, notificationSettings)
    }

    @Test
    fun `notifications blocked another way warn under an on reminder`() {
        section(granted = true, notificationsAvailable = false)
        composeRule.onNodeWithText(text("med.picker.notifications_off")).assertDoesNotExist()

        switch().performClick()

        composeRule.onNodeWithText(text("med.picker.notifications_off")).assertExists()
    }

    @Test
    fun `without exact alarms an on reminder offers Alarms and reminders`() {
        section(granted = true, exactAlarmsAllowed = false)
        composeRule.onNodeWithText(text("med.picker.open_alarm_settings")).assertDoesNotExist()

        switch().performClick()

        composeRule.onNodeWithText(text("med.picker.exact_alarms_off")).assertExists()
        composeRule.onNodeWithText(text("med.picker.open_alarm_settings")).performClick()
        assertEquals(1, alarmSettings)
    }

    @Test
    fun `an on reminder this phone never asked about offers the in-app request`() {
        section(granted = false, reminderOn = true)

        composeRule.onNodeWithText(text("med.picker.notifications_off")).assertExists()
        composeRule.onNodeWithText(text("med.picker.open_notification_settings")).assertDoesNotExist()
        composeRule.onNodeWithText(text("med.picker.allow_notifications")).performClick()

        assertEquals(1, requests)
        assertEquals(0, notificationSettings)
    }

    @Test
    fun `an on reminder after a rationale state explains from the row`() {
        section(granted = false, showRationale = true, reminderOn = true)

        composeRule.onNodeWithText(text("med.picker.allow_notifications")).performClick()

        assertEquals(1, rationales)
    }

    @Test
    fun `the rationale dialog continues or closes`() {
        var continued = 0
        var dismissed = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    NotificationRationaleDialog(onContinue = { continued++ }, onDismiss = { dismissed++ })
                }
            }
        }

        composeRule.onNodeWithText(text("med.picker.notif_rationale_title")).assertExists()
        composeRule.onNodeWithText(text("med.picker.notif_rationale_continue")).performClick()
        composeRule.onNodeWithText(text("med.picker.notif_rationale_not_now")).performClick()
        assertEquals(1, continued)
        assertEquals(1, dismissed)
    }
}
