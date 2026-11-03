package ee.nano.ui.common

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import ee.nano.notification.MedicationReminderReceiver
import ee.nano.notification.NotificationChannels
import ee.nano.testsupport.RobolectricSdk
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class NotificationCategoriesLanguageEffectTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val manager get() = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Test
    fun `the channels are renamed on every language change`() {
        NotificationChannels.refresh(app, AppLanguage.EN)
        var language by mutableStateOf(AppLanguage.ET)
        composeRule.setContent { NotificationCategoriesLanguageEffect(language) }
        composeRule.waitForIdle()
        assertNames(AppLanguage.ET)

        composeRule.runOnIdle { language = AppLanguage.EN }
        composeRule.waitForIdle()
        assertNames(AppLanguage.EN)

        composeRule.runOnIdle { language = AppLanguage.ET }
        composeRule.waitForIdle()
        assertNames(AppLanguage.ET)
    }

    private fun assertNames(language: AppLanguage) {
        assertEquals(
            AppStrings.get("notif.med_channel_name", language),
            manager.getNotificationChannel(MedicationReminderReceiver.CHANNEL_ID).name,
        )
        assertEquals(
            AppStrings.get("notif.system_channel_name", language),
            manager.getNotificationChannel(NotificationChannels.SYSTEM_CHANNEL_ID).name,
        )
    }
}
