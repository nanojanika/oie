package ee.nano.notification

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Intent
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.util.DateUtils
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class MedicationReminderAlarmTest {

    private lateinit var app: Application
    private lateinit var alarmManager: AlarmManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var originalZone: TimeZone

    @Before
    fun setUp() {
        originalZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Tallinn"))
        DiaryDatabase.resetInstanceForTests()
        app = ApplicationProvider.getApplicationContext()
        alarmManager = app.getSystemService(AlarmManager::class.java)
        notificationManager = app.getSystemService(NotificationManager::class.java)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After
    fun tearDown() {
        DiaryDatabase.resetInstanceForTests()
        TimeZone.setDefault(originalZone)
    }

    @Test
    fun `scheduling an enabled daily course sets one exact wake-up alarm at its next occurrence`() {
        val entry = entry(id = 11L, reminderTime = "09:30")

        val before = MedicationReminderScheduler.initialValidOccurrence(entry, System.currentTimeMillis())
        MedicationReminderScheduler.scheduleReminder(app, entry, "Zyrtec", personName = "Mari")
        val after = MedicationReminderScheduler.initialValidOccurrence(entry, System.currentTimeMillis())

        val alarm = alarms().single()
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)
        assertEquals("exact alarm", 0L, alarm.windowLengthMs)
        assertTrue(alarm.isAllowWhileIdle)
        assertTrue(alarm.triggerAtMs in setOf(before, after))
        val pending = shadowOf(alarm.operation)
        assertTrue(pending.isBroadcast)
        assertEquals(requestCode(null, 11L, MedicationReminderIdentity.Purpose.ALARM), pending.requestCode)
        val intent = pending.savedIntent
        assertEquals(MedicationReminderReceiver::class.java.name, intent.component?.className)
        assertEquals(11L, intent.getLongExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, -1L))
        assertEquals("Zyrtec", intent.getStringExtra(MedicationReminderReceiver.EXTRA_MED_NAME))
        assertEquals("Mari", intent.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_NAME))
        assertNull(intent.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_UID))
        assertEquals(alarm.triggerAtMs, intent.getLongExtra(MedicationReminderReceiver.EXTRA_TRIGGER_MS, -1L))
        assertEquals("09:30", intent.getStringExtra(MedicationReminderReceiver.EXTRA_REMINDER_TIME))
    }

    @Test
    fun `without the exact-alarm grant the reminder still gets an inexact wake-up alarm`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)

        MedicationReminderScheduler.scheduleReminder(app, entry(id = 12L), "Zyrtec")

        val alarm = alarms().single()
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)
        assertTrue("inexact alarm", alarm.windowLengthMs != 0L)
    }

    @Test
    fun `a disabled reminder or a course that ended yesterday schedules nothing`() {
        MedicationReminderScheduler.scheduleReminder(app, entry(id = 13L, reminderEnabled = false), "Zyrtec")
        MedicationReminderScheduler.scheduleReminder(
            app,
            entry(id = 14L, startDate = DateUtils.daysAgo(10), endDate = DateUtils.daysAgo(1)),
            "Zyrtec"
        )

        assertTrue(alarms().isEmpty())
    }

    @Test
    fun `scheduling the same course twice replaces its alarm instead of adding a second`() {
        val entry = entry(id = 15L)

        MedicationReminderScheduler.scheduleReminder(app, entry, "Zyrtec")
        MedicationReminderScheduler.scheduleReminder(app, entry.copy(reminderTime = "21:15"), "Zyrtec")

        val intent = shadowOf(alarms().single().operation).savedIntent
        assertEquals("21:15", intent.getStringExtra(MedicationReminderReceiver.EXTRA_REMINDER_TIME))
    }

    @Test
    fun `the same entry id for self and for a child keeps two separate alarms`() {
        MedicationReminderScheduler.scheduleReminder(app, entry(id = 16L), "Zyrtec")
        MedicationReminderScheduler.scheduleReminder(app, entry(id = 16L, targetUid = "child-uid"), "Zyrtec", "Kai")

        assertEquals(
            setOf(
                requestCode(null, 16L, MedicationReminderIdentity.Purpose.ALARM),
                requestCode("child-uid", 16L, MedicationReminderIdentity.Purpose.ALARM)
            ),
            alarms().map { shadowOf(it.operation).requestCode }.toSet()
        )
        assertEquals(
            setOf(null, "child-uid"),
            alarms().map { shadowOf(it.operation).savedIntent.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_UID) }.toSet()
        )
    }

    @Test
    fun `cancelling a reminder removes its alarm and snooze but leaves other courses`() {
        MedicationReminderScheduler.scheduleReminder(app, entry(id = 17L), "Zyrtec")
        MedicationReminderScheduler.snoozeReminder(app, 17L, "Zyrtec", "", targetUid = null)
        MedicationReminderScheduler.scheduleReminder(app, entry(id = 18L), "Aerius")
        assertEquals(3, alarms().size)

        MedicationReminderScheduler.cancelReminder(app, 17L, targetUid = null)

        val left = alarms().single()
        assertEquals(requestCode(null, 18L, MedicationReminderIdentity.Purpose.ALARM), shadowOf(left.operation).requestCode)
    }

    @Test
    fun `after boot only enabled active courses get their alarms back, with the medication name`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val enabledId = insertEntry(entry(id = 0L, medicationId = medId))
        val childId = insertEntry(entry(id = 0L, medicationId = medId, targetUid = "child-uid"))
        UserProfileStore(app).savePersonName("child-uid", "Kai")
        insertEntry(entry(id = 0L, medicationId = medId, reminderEnabled = false))
        insertEntry(entry(id = 0L, medicationId = medId, status = MedicationStatus.COMPLETED))

        receive(BootReminderReceiver(), Intent(Intent.ACTION_BOOT_COMPLETED))

        val byCode = alarms().associate { shadowOf(it.operation).requestCode to shadowOf(it.operation).savedIntent }
        assertEquals(
            setOf(
                requestCode(null, enabledId, MedicationReminderIdentity.Purpose.ALARM),
                requestCode("child-uid", childId, MedicationReminderIdentity.Purpose.ALARM)
            ),
            byCode.keys
        )
        val own = byCode.getValue(requestCode(null, enabledId, MedicationReminderIdentity.Purpose.ALARM))
        assertEquals("Zyrtec", own.getStringExtra(MedicationReminderReceiver.EXTRA_MED_NAME))
        val child = byCode.getValue(requestCode("child-uid", childId, MedicationReminderIdentity.Purpose.ALARM))
        assertEquals("child-uid", child.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_UID))
        assertEquals("Kai", child.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_NAME))
    }

    @Test
    fun `an app update restores alarms too`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        insertEntry(entry(id = 0L, medicationId = medId))

        receive(BootReminderReceiver(), Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        assertEquals(1, alarms().size)
    }

    @Test
    fun `the boot receiver ignores any other action`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        insertEntry(entry(id = 0L, medicationId = medId))

        val receiver = BootReminderReceiver()
        attachPendingResult(receiver)
        receiver.onReceive(app, Intent(Intent.ACTION_POWER_CONNECTED))

        assertFalse(shadowOf(receiver).wentAsync())
        assertTrue(alarms().isEmpty())
    }

    @Test
    fun `a fired alarm posts the notification and schedules the next occurrence`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(id = 0L, medicationId = medId)
        val entryId = insertEntry(stored)
        val fired = fireableAlarmFor(stored.copy(id = entryId))

        val before = System.currentTimeMillis()
        receive(MedicationReminderReceiver(), fired.intent)
        val after = System.currentTimeMillis()

        val notifications = shadowOf(notificationManager).allNotifications
        assertEquals(1, notifications.size)
        assertNotNull(
            shadowOf(notificationManager).getNotification(
                requestCode(null, entryId, MedicationReminderIdentity.Purpose.NOTIFICATION)
            )
        )
        val next = alarms().single()
        val expected = setOf(before, after).map {
            MedicationReminderScheduler.nextValidOccurrenceAfterTrigger(stored.copy(id = entryId), fired.triggerMs, it)
        }
        assertTrue(next.triggerAtMs > fired.triggerMs)
        assertTrue(next.triggerAtMs in expected)
    }

    @Test
    fun `a fired alarm for a course already taken today stays silent but still advances`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(id = 0L, medicationId = medId)
        val entryId = insertEntry(stored)
        val today = DateUtils.today()
        runBlocking {
            dao().insertMedicationTakenLog(MedicationTakenLog(medicationEntryId = entryId, date = today))
        }
        val fired = fireableAlarmFor(stored.copy(id = entryId))

        receive(MedicationReminderReceiver(), fired.intent)
        assumeTrue("crossed midnight in Tallinn", today == DateUtils.today())

        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
        assertTrue(alarms().single().triggerAtMs > fired.triggerMs)
    }

    @Test
    fun `dismissing the notification snoozes it for twenty minutes`() {
        val before = System.currentTimeMillis()
        MedicationReminderReceiver().onReceive(
            app,
            Intent(app, MedicationReminderReceiver::class.java).apply {
                action = MedicationReminderReceiver.ACTION_DISMISSED
                putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, 19L)
                putExtra(MedicationReminderReceiver.EXTRA_MED_NAME, "Zyrtec")
                putExtra(MedicationReminderReceiver.EXTRA_TARGET_UID, "child-uid")
            }
        )
        val after = System.currentTimeMillis()

        val snooze = alarms().single()
        val pending = shadowOf(snooze.operation)
        assertEquals(requestCode("child-uid", 19L, MedicationReminderIdentity.Purpose.SNOOZE), pending.requestCode)
        assertTrue(pending.savedIntent.getBooleanExtra(MedicationReminderReceiver.EXTRA_IS_SNOOZE, false))
        assertEquals("Zyrtec", pending.savedIntent.getStringExtra(MedicationReminderReceiver.EXTRA_MED_NAME))
        assertEquals("child-uid", pending.savedIntent.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_UID))
        val twentyMinutes = 20 * 60 * 1000L
        assertTrue(snooze.triggerAtMs in (before + twentyMinutes)..(after + twentyMinutes))
    }

    @Test
    fun `marking taken from the notification logs today, clears the snooze and the notification`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(id = 0L, medicationId = medId)
        val entryId = insertEntry(stored)
        receive(MedicationReminderReceiver(), fireableAlarmFor(stored.copy(id = entryId)).intent)
        val notificationCode = requestCode(null, entryId, MedicationReminderIdentity.Purpose.NOTIFICATION)
        val posted = shadowOf(notificationManager).getNotification(notificationCode)
        assertNotNull(posted)
        MedicationReminderScheduler.snoozeReminder(app, entryId, "Zyrtec", "", targetUid = null)
        val snoozeCode = requestCode(null, entryId, MedicationReminderIdentity.Purpose.SNOOZE)
        assertTrue(alarms().any { shadowOf(it.operation).requestCode == snoozeCode })

        val takenIntent = shadowOf(posted.actions.single().actionIntent).savedIntent
        assertEquals(MedicationReminderReceiver.ACTION_TAKEN, takenIntent.action)
        val today = DateUtils.today()
        receive(MedicationReminderReceiver(), takenIntent)
        assumeTrue("crossed midnight in Tallinn", today == DateUtils.today())

        assertNotNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, today, null) })
        assertTrue(alarms().none { shadowOf(it.operation).requestCode == snoozeCode })
        assertNull(shadowOf(notificationManager).getNotification(notificationCode))
        assertEquals(1, alarms().size)
    }

    private class FiredAlarm(val intent: Intent, val triggerMs: Long)

    private fun fireableAlarmFor(entry: MedicationEntry): FiredAlarm {
        MedicationReminderScheduler.scheduleReminder(app, entry, "Zyrtec")
        val alarm = alarms().single()
        val intent = shadowOf(alarm.operation).savedIntent
        alarmManager.cancel(alarm.operation!!)
        return FiredAlarm(intent, alarm.triggerAtMs)
    }

    private fun receive(receiver: BroadcastReceiver, intent: Intent) {
        val pendingResult = attachPendingResult(receiver)
        receiver.onReceive(app, intent)
        Shadow.extract<ShadowBroadcastPendingResult>(pendingResult).future.get(10, TimeUnit.SECONDS)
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

    private fun alarms(): List<ShadowAlarmManager.ScheduledAlarm> = shadowOf(alarmManager).scheduledAlarms

    private fun dao() = DiaryDatabase.getInstance(app).diaryDao()

    private fun insertEntry(entry: MedicationEntry): Long = runBlocking { dao().insertMedicationEntry(entry) }

    private fun requestCode(targetUid: String?, entryId: Long, purpose: MedicationReminderIdentity.Purpose) =
        MedicationReminderIdentity.id(targetUid, entryId, purpose)

    private fun entry(
        id: Long,
        medicationId: Long = 7L,
        startDate: String = DateUtils.daysAgo(1),
        endDate: String? = null,
        reminderEnabled: Boolean = true,
        reminderTime: String = "08:00",
        targetUid: String? = null,
        status: MedicationStatus = MedicationStatus.ACTIVE
    ) = MedicationEntry(
        id = id,
        medicationId = medicationId,
        startDate = startDate,
        endDate = endDate,
        status = status,
        reminderEnabled = reminderEnabled,
        reminderTime = reminderTime,
        targetUid = targetUid
    )
}
