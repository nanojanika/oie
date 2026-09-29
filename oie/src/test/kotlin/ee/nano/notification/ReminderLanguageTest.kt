package ee.nano.notification

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.enum.ReminderType
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ReminderLanguageTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    private fun payload() = ReminderPayload(
        entryId = 7L, medicationId = 1L, medicationName = "", notes = "", triggerMillis = 0L,
        targetUid = null, targetName = null, isSnooze = false, reminderType = ReminderType.entries.first(),
        reminderTime = "08:00", intervalDays = 1, weekdays = "", startDate = null, endDate = null, remoteId = null
    )

    @Test
    @Config(qualifiers = "et")
    fun `english app language on an estonian device gives an english reminder and channel`() {
        UserProfileStore(app).setLanguage(AppLanguage.EN)
        assertEquals(AppLanguage.EN, reminderLanguage(app))

        MedicationReminderReceiver().showNotification(app, payload())

        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertEquals("Medication reminders", manager.getNotificationChannel(MedicationReminderReceiver.CHANNEL_ID).name)
        val posted = shadowOf(manager).allNotifications.single()
        assertEquals("Taken", posted.actions.single().title)
        assertEquals("", shadowOf(posted.deleteIntent).savedIntent.getStringExtra(MedicationReminderReceiver.EXTRA_MED_NAME))
    }

    @Test
    @Config(qualifiers = "en")
    fun `estonian app language on an english device gives an estonian reminder and channel`() {
        UserProfileStore(app).setLanguage(AppLanguage.ET)
        assertEquals(AppLanguage.ET, reminderLanguage(app))

        MedicationReminderReceiver().showNotification(app, payload())

        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertEquals("Ravimi meeldetuletused", manager.getNotificationChannel(MedicationReminderReceiver.CHANNEL_ID).name)
        assertEquals("Võetud", shadowOf(manager).allNotifications.single().actions.single().title)
    }
}
