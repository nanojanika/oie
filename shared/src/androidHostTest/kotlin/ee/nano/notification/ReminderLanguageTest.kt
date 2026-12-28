package ee.nano.notification

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.UserProfileStore
import ee.nano.data.local.keyValueStore
import ee.nano.domain.enum.ReminderType
import ee.nano.shared.R
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.startReceiverGraph
import ee.nano.testsupport.stopReceiverGraph
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ReminderLanguageTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        startReceiverGraph(app)
        registerAppLauncher()
    }

    @After
    fun tearDown() {
        stopReceiverGraph()
    }

    private fun registerAppLauncher() {
        val launcher = ComponentName(app.packageName, "ee.nano.app.MainActivity")
        val packages = shadowOf(app.packageManager)
        packages.addActivityIfNotPresent(launcher)
        packages.addIntentFilterForActivity(launcher, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    private fun profileStore() = UserProfileStore(app.keyValueStore(UserProfileStore.PREFS_NAME))

    private fun payload(name: String = "", isCustom: Boolean = false) = ReminderPayload(
        entryId = 7L,
        medicationId = 1L,
        medicationName = name,
        notes = "",
        triggerMillis = 0L,
        targetUid = null,
        targetName = null,
        isSnooze = false,
        reminderType = ReminderType.entries.first(),
        reminderTime = "08:00",
        intervalDays = 1,
        weekdays = "",
        startDate = null,
        endDate = null,
        remoteId = null,
        isCustom = isCustom
    )

    @Test
    fun `a custom medication keeps its typed name in the reminder and its snooze keeps the flag`() {
        profileStore().setLanguage(AppLanguage.EN)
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
        val intent = Intent().putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, 3L)
        assertEquals(false, ReminderPayload.from(intent, 0L)?.isCustom)
        intent.putExtra(MedicationReminderReceiver.EXTRA_IS_CUSTOM, true)
        assertEquals(true, ReminderPayload.from(intent, 0L)?.isCustom)
    }

    @Test
    @Config(qualifiers = "et")
    fun `english app language on an estonian device gives an english reminder and channel`() {
        profileStore().setLanguage(AppLanguage.EN)
        assertEquals(AppLanguage.EN, reminderLanguage())

        MedicationReminderReceiver().showNotification(app, payload())

        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertEquals("Medication reminders", manager.getNotificationChannel(MedicationReminderReceiver.CHANNEL_ID).name)
        val posted = shadowOf(manager).allNotifications.single()
        assertEquals("Taken", posted.actions.single().title)
        assertEquals("the app's own icons", R.drawable.ic_notification, posted.smallIcon.resId)
        assertEquals(R.drawable.ic_notification_taken, posted.actions.single().getIcon().resId)
        assertEquals("the channel no longer sets lock-screen visibility, so the reminder does", Notification.VISIBILITY_PRIVATE, posted.visibility)
        assertEquals("Medication reminder", posted.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("", shadowOf(posted.deleteIntent).savedIntent.getStringExtra(MedicationReminderReceiver.EXTRA_MED_NAME))
    }

    @Test
    fun `a locked screen shows only the reminder title in the app language`() {
        profileStore().setLanguage(AppLanguage.ET)
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        MedicationReminderReceiver().showNotification(app, payload("Desloratadine", isCustom = true).copy(targetName = "Mia", notes = "Söögi ajal"))

        val posted = shadowOf(manager).allNotifications.single()
        assertEquals("Mia: Desloratadine", shadowOf(posted).contentTitle)
        assertEquals(Notification.VISIBILITY_PRIVATE, posted.visibility)
        val public = posted.publicVersion
        assertEquals("Ravimi meeldetuletus", public.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(null, public.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertEquals(null, public.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        assertEquals("no Taken button on a locked screen", 0, public.actions?.size ?: 0)
        val tap = shadowOf(posted.contentIntent).savedIntent
        assertEquals(7L, tap.getLongExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, -1L))
        assertEquals(false, tap.getBooleanExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID_IS_REMOTE, true))
        manager.cancelAll()
        MedicationReminderReceiver().showNotification(app, payload().copy(entryId = 900L, remoteId = 900L))
        val synced = shadowOf(shadowOf(manager).allNotifications.single().contentIntent).savedIntent
        assertEquals(true, synced.getBooleanExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID_IS_REMOTE, false))
    }

    @Test
    fun `a blank person name gives the bare medication name, not a colon prefix`() {
        profileStore().setLanguage(AppLanguage.EN)
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        MedicationReminderReceiver().showNotification(app, payload("Desloratadine", isCustom = true).copy(targetName = ""))
        assertEquals("Desloratadine", shadowOf(shadowOf(manager).allNotifications.single()).contentTitle)
        manager.cancelAll()

        MedicationReminderReceiver().showNotification(app, payload("Desloratadine", isCustom = true).copy(targetName = "Mia"))
        assertEquals("Mia: Desloratadine", shadowOf(shadowOf(manager).allNotifications.single()).contentTitle)
    }

    @Test
    fun `refresh creates both channels with their ids, importances and app-language names`() {
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        NotificationChannels.refresh(app, AppLanguage.EN)

        val medication = manager.getNotificationChannel(MedicationReminderReceiver.CHANNEL_ID)
        assertEquals("Medication reminders", medication.name)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, medication.importance)
        assertEquals(true, medication.shouldVibrate())
        assertEquals(true, medication.shouldShowLights())
        assertEquals(AppStrings.get("notif.med_channel_desc", AppLanguage.EN), medication.description)
        val system = manager.getNotificationChannel(NotificationChannels.SYSTEM_CHANNEL_ID)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, system.importance)
        assertEquals(AppStrings.get("notif.system_channel_name", AppLanguage.EN), system.name)
        assertEquals(AppStrings.get("notif.system_channel_desc", AppLanguage.EN), system.description)

        NotificationChannels.refresh(app, AppLanguage.ET)
        assertEquals("Ravimi meeldetuletused", manager.getNotificationChannel(MedicationReminderReceiver.CHANNEL_ID).name)
        assertEquals(AppStrings.get("notif.system_channel_name", AppLanguage.ET), manager.getNotificationChannel(NotificationChannels.SYSTEM_CHANNEL_ID).name)
    }

    @Test
    @Config(qualifiers = "en")
    fun `estonian app language on an english device gives an estonian reminder and channel`() {
        profileStore().setLanguage(AppLanguage.ET)
        assertEquals(AppLanguage.ET, reminderLanguage())

        MedicationReminderReceiver().showNotification(app, payload())

        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertEquals("Ravimi meeldetuletused", manager.getNotificationChannel(MedicationReminderReceiver.CHANNEL_ID).name)
        assertEquals("Võetud", shadowOf(manager).allNotifications.single().actions.single().title)
    }
}
