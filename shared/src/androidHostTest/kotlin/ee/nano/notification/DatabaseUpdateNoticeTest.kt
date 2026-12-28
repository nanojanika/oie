package ee.nano.notification

import ee.nano.shared.R
import ee.nano.testsupport.bindReceiverMedications
import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteFullException
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.DiaryDatabase
import ee.nano.domain.enum.DatabaseOpenFailure
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.closeReceiverDatabase
import ee.nano.testsupport.receiverProfileStore
import ee.nano.testsupport.receiverScheduler
import ee.nano.testsupport.startReceiverGraph
import ee.nano.testsupport.stopReceiverGraph
import ee.nano.util.AppLanguage
import io.mockk.Called
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class DatabaseUpdateNoticeTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val manager get() = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Before
    fun setUp() {
        registerLauncherActivity()
        startReceiverGraph(app)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun tearDown() {
        stopReceiverGraph()
    }

    private fun registerLauncherActivity() {
        val launcher = ComponentName(app.packageName, "ee.nano.app.MainActivity")
        val packageManager = shadowOf(app.packageManager)
        packageManager.addActivityIfNotPresent(launcher)
        packageManager.addIntentFilterForActivity(
            launcher,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        )
    }

    private fun notice(): Notification? =
        shadowOf(manager).getNotification(DatabaseUpdateNotice.NOTIFICATION_TAG, DatabaseUpdateNotice.NOTIFICATION_ID)

    private fun failingOpen(): (Context) -> DiaryDatabase = { error("A migration from 99 to 15 was required but not found") }

    @Test
    fun `a failed open posts an ongoing estonian notice and returns no database`() {
        receiverProfileStore().setLanguage(AppLanguage.ET)

        assertNull(DatabaseUpdateNotice.openOrNotify(app, failingOpen()))

        val posted = checkNotNull(notice())
        assertEquals("Päeviku andmebaas vajab uuendust", posted.extras.getString(Notification.EXTRA_TITLE))
        assertTrue(posted.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertTrue(posted.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertEquals(0, posted.flags and Notification.FLAG_AUTO_CANCEL)
        assertNotNull("tapping the notice opens the app", posted.contentIntent)
        assertTrue(shadowOf(posted.contentIntent).isImmutable)
    }

    @Test
    fun `the notice is on the system channel with the app icon, so blocking reminders does not hide it`() {
        assertNull(DatabaseUpdateNotice.openOrNotify(app, failingOpen()))

        val posted = checkNotNull(notice())
        assertEquals("the system channel", NotificationChannels.SYSTEM_CHANNEL_ID, posted.channelId)
        assertEquals(R.drawable.ic_notification, posted.smallIcon.resId)
        assertNotNull(manager.getNotificationChannel(NotificationChannels.SYSTEM_CHANNEL_ID))
        @Suppress("DEPRECATION")
        assertEquals("heads-up below Android 8", Notification.PRIORITY_HIGH, posted.priority)
        val reminderLaunch = checkNotNull(app.packageManager.getLaunchIntentForPackage(app.packageName))
        assertFalse("never the same PendingIntent as a reminder tap", shadowOf(posted.contentIntent).savedIntent.filterEquals(reminderLaunch))
    }

    @Test
    fun `with the system channel blocked the notice falls back to the medication channel`() {
        manager.createNotificationChannel(
            NotificationChannel(NotificationChannels.SYSTEM_CHANNEL_ID, "System", NotificationManager.IMPORTANCE_NONE)
        )

        assertNull(DatabaseUpdateNotice.openOrNotify(app, failingOpen()))

        assertEquals(MedicationReminderReceiver.CHANNEL_ID, checkNotNull(notice()).channelId)
    }

    @Test
    fun `tapping the notice brings a running app forward instead of recreating it`() {
        assertNull(DatabaseUpdateNotice.openOrNotify(app, failingOpen()))

        val opened = shadowOf(checkNotNull(notice()).contentIntent).savedIntent
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        assertEquals("the tap reaches a running MainActivity through onNewIntent", flags, opened.flags and flags)
    }

    @Test
    fun `a full disk posts the could-not-open notice, not the update one`() {
        receiverProfileStore().setLanguage(AppLanguage.ET)

        assertNull(DatabaseUpdateNotice.openOrNotify(app, { throw SQLiteFullException("database or disk is full") }))

        assertEquals("Päevikut ei saa avada", notice()?.extras?.getString(Notification.EXTRA_TITLE))
    }

    @Test
    fun `a lock file Room3 cannot create posts the could-not-open notice, not the update one`() {
        receiverProfileStore().setLanguage(AppLanguage.EN)
        val db = app.getDatabasePath("pollen_diary.db")
        val lock = File(db.path + ".lck")
        lock.deleteRecursively()
        assertTrue(File(lock, "blocker").let { it.parentFile!!.mkdirs() && it.createNewFile() })
        try {
            assertNull(DatabaseUpdateNotice.openOrNotify(app))

            assertEquals("The diary cannot be opened", notice()?.extras?.getString(Notification.EXTRA_TITLE))
        } finally {
            closeReceiverDatabase()
            lock.deleteRecursively()
            app.deleteDatabase("pollen_diary.db")
        }
    }

    @Test
    fun `an interrupt during the open waits for it and is set again afterwards`() {
        val caller = Thread.currentThread()
        try {
            val result = DatabaseUpdateNotice.uninterruptibly {
                caller.interrupt()
                Thread.sleep(200)
                42
            }

            assertEquals(42, result)
            assertTrue(Thread.interrupted())
        } finally {
            Thread.interrupted()
        }
    }

    @Test
    fun `a failing open is rethrown with its own type and message, so needsUpdate still sees it`() {
        val thrown = assertThrows(IllegalStateException::class.java) {
            DatabaseUpdateNotice.uninterruptibly<Unit> { error("A migration from 16 to 17 was required but not found.") }
        }

        assertTrue(DatabaseUpdateNotice.needsUpdate(thrown))
        assertFalse(Thread.currentThread().isInterrupted)
    }

    @Test
    fun `an open on an interrupted thread still opens and keeps the interrupt flag`() {
        try {
            Thread.currentThread().interrupt()

            assertNotNull(DatabaseUpdateNotice.openOrNotify(app))
            assertTrue(Thread.interrupted())
        } finally {
            Thread.interrupted()
            closeReceiverDatabase()
            app.deleteDatabase("pollen_diary.db")
        }
    }

    @Test
    fun `the notice follows an english app language`() {
        receiverProfileStore().setLanguage(AppLanguage.EN)

        DatabaseUpdateNotice.openOrNotify(app, failingOpen())

        assertEquals("The diary database needs an update", notice()?.extras?.getString(Notification.EXTRA_TITLE))
        assertEquals(
            "The diary can't be opened because the app needs an update. Update the app so that the diary and reminders work again.",
            notice()?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        )
    }

    @Test
    fun `a later successful open removes the notice`() {
        DatabaseUpdateNotice.openOrNotify(app, failingOpen())
        assertNotNull(notice())

        assertNotNull(DatabaseUpdateNotice.openOrNotify(app))

        assertNull(notice())
    }

    @Test
    fun `without the notification permission nothing is posted`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        assertNull(DatabaseUpdateNotice.openOrNotify(app, failingOpen()))

        assertNull(notice())
    }

    @Test
    fun `the taken action on a downgraded database posts the notice instead of recording`() {
        downgradeDatabaseFile()
        val medications = watchedMedications()

        runBlocking { recordReminderTaken(app, course = ReminderCourseRef(7L), targetUid = null, sync = TakenActionSync()) }

        assertNotNull(notice())
        verify { medications wasNot Called }
    }

    @Test
    fun `an alarm on a downgraded database posts the notice and still delivers the reminder`() {
        downgradeDatabaseFile()
        val medications = watchedMedications()
        val payload = ReminderPayload(
            entryId = 7L,
            medicationId = 1L,
            medicationName = "Zyrtec",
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
            remoteId = null
        )

        val validation = runBlocking { MedicationReminderReceiver().validateLocally(app, payload, "2026-09-29") }

        assertEquals(ReminderValidation.Unavailable, validation)
        assertNotNull(notice())
        verify { medications wasNot Called }
    }

    @Test
    fun `boot rescheduling on a downgraded database posts the notice and finishes`() {
        downgradeDatabaseFile()
        val medications = watchedMedications()
        var finished = false
        var failure: Throwable? = null

        runBlocking {
            completeBootRescheduling(
                reschedule = { rescheduleAfterBoot() },
                onFailure = { failure = it },
                finish = { finished = true }
            )
        }

        assertTrue(finished)
        assertNull(failure)
        assertNotNull(notice())
        verify { medications wasNot Called }
    }

    @Test
    fun `reschedule-all on a downgraded database posts the notice and queries nothing`() {
        downgradeDatabaseFile()
        val medications = watchedMedications()

        val rescheduled = runBlocking { receiverScheduler().rescheduleAllRemindersGated() }

        assertFalse(rescheduled)
        assertNotNull(notice())
        verify { medications wasNot Called }
    }

    @Test
    fun `reschedule-all on a database that opens reads the courses from room`() {
        val medications = watchedMedications()

        val rescheduled = runBlocking { receiverScheduler().rescheduleAllRemindersGated() }

        assertTrue(rescheduled)
        assertNull(notice())
        coVerify { medications.getActiveMedicationEntries(any()) }
    }

    @Test
    fun `an sqlite error posts the could-not-open notice and reports the failure`() {
        receiverProfileStore().setLanguage(AppLanguage.EN)
        val result = DatabaseUpdateNotice.openForResult(app) { throw SQLiteDiskIOException("disk I/O error") }

        assertEquals(DatabaseOpenResult.Failed(DatabaseOpenFailure.CANNOT_OPEN), result)
        assertEquals("The diary cannot be opened", notice()?.extras?.getString(Notification.EXTRA_TITLE))
        assertEquals(
            "The diary database could not be opened. Free up space on the phone or restart it.",
            notice()?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        )
    }

    @Test
    fun `a schema failure reports needs-update and a successful open reports nothing`() {
        receiverProfileStore().setLanguage(AppLanguage.EN)
        assertEquals(DatabaseOpenResult.Failed(DatabaseOpenFailure.NEEDS_UPDATE), DatabaseUpdateNotice.openForResult(app, failingOpen()))
        assertEquals("The diary database needs an update", notice()?.extras?.getString(Notification.EXTRA_TITLE))

        assertTrue(DatabaseUpdateNotice.openForResult(app) is DatabaseOpenResult.Opened)
        assertNull(notice())
    }

    private fun watchedMedications(): IMedicationRepository =
        mockk<IMedicationRepository>(relaxed = true).also { mock -> bindReceiverMedications(app, mock) }

    private fun downgradeDatabaseFile() {
        val file = app.getDatabasePath("pollen_diary.db")
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { it.version = 999 }
    }
}
