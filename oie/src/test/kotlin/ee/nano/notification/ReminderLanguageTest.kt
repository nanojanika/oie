package ee.nano.notification

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.UserProfileStore
import ee.nano.data.local.DiaryDatabase
import ee.nano.domain.enum.ReminderType
import ee.nano.testsupport.startReceiverKoin
import ee.nano.testsupport.stopReceiverKoin
import ee.nano.util.AppLanguage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ReminderLanguageTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        DiaryDatabase.resetInstanceForTests()
        startReceiverKoin(app)
    }

    @After
    fun tearDown() {
        stopReceiverKoin()
        DiaryDatabase.resetInstanceForTests()
    }

    private fun payload(name: String = "", isCustom: Boolean = false) = ReminderPayload(
        entryId = 7L, medicationId = 1L, medicationName = name, notes = "", triggerMillis = 0L,
        targetUid = null, targetName = null, isSnooze = false, reminderType = ReminderType.entries.first(),
        reminderTime = "08:00", intervalDays = 1, weekdays = "", startDate = null, endDate = null, remoteId = null,
        isCustom = isCustom
    )

    @Test
    fun `a custom medication keeps its typed name in the reminder and its snooze keeps the flag`() {
        UserProfileStore(app).setLanguage(AppLanguage.EN)
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        MedicationReminderReceiver().showNotification(app, payload("Loratadiiin (Claritin)", isCustom = true))
        val custom = shadowOf(manager).allNotifications.single()
        assertEquals("Loratadiiin (Claritin)", shadowOf(custom).contentTitle)
        val snooze = shadowOf(custom.deleteIntent).savedIntent
        assertEquals(true, snooze.getBooleanExtra(MedicationReminderReceiver.EXTRA_IS_CUSTOM, false))
        manager.cancelAll()

        MedicationReminderReceiver().showNotification(app, payload("Loratadiiin (Claritin)"))
        assertEquals("Loratadine (Claritin)", shadowOf(shadowOf(manager).allNotifications.single()).contentTitle)
    }

    @Test
    fun `an alarm set before the flag was carried reads as predefined`() {
        val intent = android.content.Intent().putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, 3L)
        assertEquals(false, ReminderPayload.from(intent)?.isCustom)
        intent.putExtra(MedicationReminderReceiver.EXTRA_IS_CUSTOM, true)
        assertEquals(true, ReminderPayload.from(intent)?.isCustom)
    }

    @Test
    @Config(qualifiers = "et")
    fun `english app language on an estonian device gives an english reminder and channel`() {
        UserProfileStore(app).setLanguage(AppLanguage.EN)
        assertEquals(AppLanguage.EN, reminderLanguage())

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
        assertEquals(AppLanguage.ET, reminderLanguage())

        MedicationReminderReceiver().showNotification(app, payload())

        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertEquals("Ravimi meeldetuletused", manager.getNotificationChannel(MedicationReminderReceiver.CHANNEL_ID).name)
        assertEquals("Võetud", shadowOf(manager).allNotifications.single().actions.single().title)
    }
}
