package ee.nano.notification

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Intent
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.sync.AccountDeletionGuard
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.bindReceiverSyncRoles
import ee.nano.testsupport.daysAgo
import ee.nano.testsupport.pendingIntent
import ee.nano.testsupport.receiverDatabase
import ee.nano.testsupport.receiverDeletionGuard
import ee.nano.testsupport.receiverScheduler
import ee.nano.testsupport.startReceiverGraph
import ee.nano.testsupport.stopReceiverGraph
import ee.nano.util.DateUtils
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.TransitionHandler.Companion.USE_OFFSET_BEFORE
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowBroadcastPendingResult
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Clock

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ReminderDuringAccountDeletionTest {

    private lateinit var app: Application
    private lateinit var alarmManager: AlarmManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var originalZone: TimeZone
    private lateinit var clock: TestClock
    private lateinit var scheduler: MedicationReminderScheduler
    private lateinit var guard: AccountDeletionGuard
    private val roles = FakeSyncRoles().apply { currentUid.value = OWN }

    @Before
    fun setUp() {
        originalZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Tallinn"))
        app = ApplicationProvider.getApplicationContext()
        val today = Clock.System.now().toLocalDateTime(DateUtils.APP_ZONE).date
        clock = TestClock(today.atTime(12, 0).toInstant(DateUtils.APP_ZONE, USE_OFFSET_BEFORE))
        startReceiverGraph(app, clock)
        bindReceiverSyncRoles(roles)
        scheduler = receiverScheduler()
        guard = receiverDeletionGuard()
        alarmManager = app.getSystemService(AlarmManager::class.java)
        notificationManager = app.getSystemService(NotificationManager::class.java)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After
    fun tearDown() {
        stopReceiverGraph()
        TimeZone.setDefault(originalZone)
    }

    @Test
    fun `an alarm that fires while the account is deleted shows nothing, records nothing and arms nothing`() {
        val (entryId, fired) = shownCourse(remoteId = 701L, show = false)

        holdingDeletion { receive(MedicationReminderReceiver(), fired) }

        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
        assertTrue("no next occurrence", alarms().isEmpty())
        assertNull("the fire is not recorded", ReminderFireLog.lastFired(app, null, 701L))
        assertNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, DateUtils.today(clock), null) })
    }

    @Test
    fun `a taken tap while the account is deleted clears the notification and snooze and writes nothing`() {
        val (entryId, _) = shownCourse(remoteId = 702L)
        val posted = shadowOf(notificationManager).getNotification(code(702L, MedicationReminderIdentity.Purpose.NOTIFICATION))
        assertNotNull(posted)
        scheduler.snoozeReminder(payload(702L))
        assertTrue(alarms().any { it.code == code(702L, MedicationReminderIdentity.Purpose.SNOOZE) })
        val taken = shadowOf(posted.actions.single().actionIntent).savedIntent

        holdingDeletion { receive(MedicationReminderReceiver(), taken) }

        assertNull("notification cleared", shadowOf(notificationManager).getNotification(code(702L, MedicationReminderIdentity.Purpose.NOTIFICATION)))
        assertTrue("snooze cleared", alarms().none { it.code == code(702L, MedicationReminderIdentity.Purpose.SNOOZE) })
        assertNull("no taken log", runBlocking { dao().getMedicationTakenLogForDate(entryId, DateUtils.today(clock), null) })
        assertTrue("no upload", roles.calls.none { it.name == "uploadMedicationTakenLogAwait" })
    }

    @Test
    fun `a swipe while the account is deleted arms no snooze`() {
        shownCourse(remoteId = 703L)
        val posted = shadowOf(notificationManager).getNotification(code(703L, MedicationReminderIdentity.Purpose.NOTIFICATION))
        val dismiss = shadowOf(posted.deleteIntent).savedIntent
        alarms().forEach { alarmManager.cancel(it.pendingIntent) }

        holdingDeletion { MedicationReminderReceiver().onReceive(app, dismiss) }

        assertTrue(alarms().isEmpty())
        assertFalse(holdingDeletion { scheduler.snoozeReminder(payload(703L)) })
    }

    @Test
    fun `boot and a replan while the account is deleted arm nothing and leave the install replan pending`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        insertEntry(entry(medId))

        holdingDeletion {
            receive(BootReminderReceiver(), Intent(Intent.ACTION_BOOT_COMPLETED))
            assertFalse(runBlocking { scheduler.replanAllReminders() })
            scheduler.scheduleReminder(entry(medId).copy(id = 99L), "Zyrtec", isCustom = false)
        }

        assertTrue(alarms().isEmpty())
    }

    @Test
    fun `a taken action marked before a deletion and run after it ended writes nothing`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val entryId = insertEntry(entry(medId).copy(remoteId = 704L))
        val since = guard.since()
        holdingDeletion { }

        runBlocking {
            recordReminderTaken(app, ReminderCourseRef(entryId, 704L), null, sync = TakenActionSync(roles, roles, roles, deletions = since))
        }

        assertNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, DateUtils.today(clock), null) })
        assertTrue(roles.calls.none { it.name == "uploadMedicationTakenLogAwait" })
    }

    @Test
    fun `after a finished deletion a new course's alarm is shown, advanced and its taken tap uploads`() {
        deletedAccount()
        val (entryId, _) = shownCourse(remoteId = 705L)
        val posted = shadowOf(notificationManager).getNotification(code(705L, MedicationReminderIdentity.Purpose.NOTIFICATION))
        assertNotNull(posted)
        assertEquals(1, alarms().size)

        receive(MedicationReminderReceiver(), shadowOf(posted.actions.single().actionIntent).savedIntent)

        assertNotNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, DateUtils.today(clock), null) })
        assertEquals(1, roles.calls.count { it.name == "uploadMedicationTakenLogAwait" })
    }

    @Test
    fun `after a deletion in this process a taken tap whose course is gone from Room sends no fact`() {
        val (entryId, _) = shownCourse(remoteId = 706L)
        val posted = shadowOf(notificationManager).getNotification(code(706L, MedicationReminderIdentity.Purpose.NOTIFICATION))
        val taken = shadowOf(posted.actions.single().actionIntent).savedIntent
        deletedAccount()
        runBlocking { dao().deleteMedicationEntryById(entryId) }
        roles.currentUid.value = "new-anonymous"

        receive(MedicationReminderReceiver(), taken)

        assertNull("notification cleared", shadowOf(notificationManager).getNotification(code(706L, MedicationReminderIdentity.Purpose.NOTIFICATION)))
        assertTrue("no fact in the next account", roles.calls.none { it.name == "uploadMedicationTakenLogAwait" })
    }

    @Test
    fun `an alarm that outlived the deletion is shown for the deleted account, so its taken tap sends no fact`() {
        val (entryId, fired) = shownCourse(remoteId = 711L, show = false)
        assertEquals("armed for the account signed in", OWN, fired.getStringExtra(MedicationReminderReceiver.EXTRA_ACCOUNT_UID))
        deletedAccount()
        runBlocking { dao().deleteMedicationEntryById(entryId) }
        roles.currentUid.value = "new-anonymous"

        receive(MedicationReminderReceiver(), fired)
        val posted = shadowOf(notificationManager).getNotification(code(711L, MedicationReminderIdentity.Purpose.NOTIFICATION))
        val taken = shadowOf(posted.actions.single().actionIntent).savedIntent
        assertEquals(OWN, taken.getStringExtra(MedicationReminderReceiver.EXTRA_ACCOUNT_UID))
        receive(MedicationReminderReceiver(), taken)

        assertTrue("no fact in the next account", roles.calls.none { it.name == "uploadMedicationTakenLogAwait" })
    }

    @Test
    fun `after a deletion whose local wipe failed a taken tap sends no fact, also with its Room course`() {
        val (entryId, _) = shownCourse(remoteId = 707L)
        val posted = shadowOf(notificationManager).getNotification(code(707L, MedicationReminderIdentity.Purpose.NOTIFICATION))
        val taken = shadowOf(posted.actions.single().actionIntent).savedIntent
        deletedAccount(wipeFailed = true)
        roles.currentUid.value = "new-anonymous"

        receive(MedicationReminderReceiver(), taken)

        assertTrue("no fact in the next account", roles.calls.none { it.name == "uploadMedicationTakenLogAwait" })
        assertNotNull("its own row is marked, held with the queue", runBlocking { dao().getMedicationTakenLogForDate(entryId, DateUtils.today(clock), null) })
    }

    @Test
    fun `a tap without the shown-for account, after a deletion in this process and with no Room course, sends no fact`() {
        deletedAccount()

        runBlocking {
            recordReminderTaken(app, ReminderCourseRef(708L, 708L), null, sync = TakenActionSync(roles, roles, roles, deletions = guard.since()))
        }

        assertTrue(roles.calls.none { it.name == "uploadMedicationTakenLogAwait" })
    }

    @Test
    fun `after a deletion in this process a tap shown for the account signed in now still sends its fact without a Room course`() {
        deletedAccount()
        roles.currentUid.value = "new-anonymous"

        runBlocking {
            recordReminderTaken(
                app,
                ReminderCourseRef(710L, 710L),
                null,
                sync = TakenActionSync(roles, roles, roles, deletions = guard.since(), shownForUid = "new-anonymous")
            )
        }

        assertEquals("a synced course of the next account not in Room yet", 1, roles.calls.count { it.name == "uploadMedicationTakenLogAwait" })
    }

    @Test
    fun `a tap on a notification shown for another account marks only its own Room row and sends no fact`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val entryId = insertEntry(entry(medId).copy(remoteId = 709L))

        runBlocking {
            recordReminderTaken(
                app,
                ReminderCourseRef(709L, 709L),
                null,
                sync = TakenActionSync(roles, roles, roles, deletions = guard.since(), shownForUid = "previous-uid")
            )
        }

        assertNotNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, DateUtils.today(clock), null) })
        assertTrue(roles.calls.none { it.name == "uploadMedicationTakenLogAwait" })
    }

    private fun deletedAccount(wipeFailed: Boolean = false) = runBlocking {
        guard.runIfFree(Unit) {
            guard.remoteFinished()
            if (wipeFailed) guard.localWipeFailed()
        }
    }

    private fun <T> holdingDeletion(block: () -> T): T {
        val held = CountDownLatch(1)
        val release = CompletableDeferred<Unit>()
        val deletion = Thread {
            runBlocking {
                guard.runIfFree(Unit) {
                    held.countDown()
                    release.await()
                }
            }
        }.apply { start() }
        assertTrue(held.await(5, TimeUnit.SECONDS))
        try {
            return block()
        } finally {
            release.complete(Unit)
            deletion.join(5_000)
            assertFalse(guard.running.value)
        }
    }

    private fun shownCourse(remoteId: Long, show: Boolean = true): Pair<Long, Intent> {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(medId).copy(remoteId = remoteId)
        val entryId = insertEntry(stored)
        scheduler.scheduleReminder(stored.copy(id = entryId), "Zyrtec", isCustom = false)
        val alarm = alarms().single()
        val intent = shadowOf(alarm.pendingIntent).savedIntent
        alarmManager.cancel(alarm.pendingIntent)
        if (show) receive(MedicationReminderReceiver(), intent)
        return entryId to intent
    }

    private fun payload(entryId: Long) = ReminderPayload(
        entryId = entryId,
        medicationId = 7L,
        medicationName = "Zyrtec",
        notes = "",
        triggerMillis = clock.now.toEpochMilliseconds(),
        targetUid = null,
        targetName = null,
        isSnooze = false,
        reminderType = ReminderType.DAYS,
        reminderTime = "08:00",
        intervalDays = 1,
        weekdays = "",
        startDate = DateUtils.daysAgo(1),
        endDate = null,
        remoteId = entryId,
        doseDay = DateUtils.today(clock),
        snoozeCount = 0
    )

    private fun receive(receiver: BroadcastReceiver, intent: Intent) {
        val pendingResult = attachPendingResult(receiver)
        receiver.onReceive(app, intent)
        if (shadowOf(receiver).wentAsync()) {
            Shadow.extract<ShadowBroadcastPendingResult>(pendingResult).future.get(10, TimeUnit.SECONDS)
        }
    }

    private fun attachPendingResult(receiver: BroadcastReceiver): BroadcastReceiver.PendingResult {
        val pendingResult = ReflectionHelpers.callStaticMethod<BroadcastReceiver.PendingResult>(
            ShadowBroadcastPendingResult::class.java,
            "create",
            ClassParameter.from(Int::class.javaPrimitiveType, 0),
            ClassParameter.from(String::class.java, null),
            ClassParameter.from(Bundle::class.java, null),
            ClassParameter.from(Boolean::class.javaPrimitiveType, false)
        )
        ReflectionHelpers.callInstanceMethod<Unit>(
            receiver,
            "setPendingResult",
            ClassParameter.from(BroadcastReceiver.PendingResult::class.java, pendingResult)
        )
        return pendingResult
    }

    private val ShadowAlarmManager.ScheduledAlarm.code: Int get() = shadowOf(pendingIntent).requestCode

    private fun alarms(): List<ShadowAlarmManager.ScheduledAlarm> = shadowOf(alarmManager).scheduledAlarms

    private fun code(entryId: Long, purpose: MedicationReminderIdentity.Purpose) = MedicationReminderIdentity.id(null, entryId, purpose)

    private fun dao() = receiverDatabase().diaryDao()

    private fun insertEntry(entry: MedicationEntry): Long = runBlocking { dao().insertMedicationEntry(entry) }

    private fun entry(medicationId: Long) = MedicationEntry(
        medicationId = medicationId,
        startDate = DateUtils.daysAgo(1),
        reminderEnabled = true,
        reminderTime = "08:00"
    )

    private companion object {
        const val OWN = "own-uid"
    }
}
