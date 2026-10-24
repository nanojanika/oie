package ee.nano.notification

import android.Manifest
import ee.nano.testsupport.daysAgo
import ee.nano.testsupport.today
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
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.SyncAuthState
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.receiverScheduler
import ee.nano.testsupport.startReceiverKoin
import ee.nano.testsupport.stopReceiverKoin
import ee.nano.util.DateUtils
import ee.nano.testsupport.pendingIntent
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.loadKoinModules
import org.koin.dsl.binds
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowBroadcastPendingResult
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class MedicationReminderAlarmTest {

    private lateinit var app: Application
    private lateinit var alarmManager: AlarmManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var originalZone: TimeZone
    private lateinit var clock: TestClock
    private lateinit var scheduler: MedicationReminderScheduler

    @Before
    fun setUp() {
        originalZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(DEVICE_ZONE))
        app = ApplicationProvider.getApplicationContext()
        clock = TestClock(Clock.System.now())
        startReceiverKoin(app, clock)
        scheduler = receiverScheduler()
        alarmManager = app.getSystemService(AlarmManager::class.java)
        notificationManager = app.getSystemService(NotificationManager::class.java)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After
    fun tearDown() {
        stopReceiverKoin()
        TimeZone.setDefault(originalZone)
    }

    @Test
    fun `scheduling an enabled daily course sets one exact wake-up alarm at its next occurrence`() {
        val entry = entry(id = 11L, reminderTime = "09:30")

        scheduler.scheduleReminder(entry, "Zyrtec", personName = "Mari", isCustom = false)

        val alarm = alarms().single()
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.getType())
        assertEquals("exact alarm", 0L, alarm.windowLengthMs)
        assertTrue(alarm.isAllowWhileIdle)
        assertEquals(MedicationReminderScheduler.initialValidOccurrence(entry, clock.millis()), alarm.triggerAtMs)
        val pending = shadowOf(alarm.pendingIntent)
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

        scheduler.scheduleReminder(entry(id = 12L), "Zyrtec", isCustom = false)

        val alarm = alarms().single()
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.getType())
        assertTrue("inexact alarm", alarm.windowLengthMs != 0L)
        assertTrue("still fires in Doze", alarm.isAllowWhileIdle)
    }

    @Test
    fun `a disabled reminder or a course that ended yesterday schedules nothing`() {
        scheduler.scheduleReminder(entry(id = 13L, reminderEnabled = false), "Zyrtec", isCustom = false)
        scheduler.scheduleReminder(
            entry(id = 14L, startDate = DateUtils.daysAgo(10), endDate = DateUtils.daysAgo(1)),
            "Zyrtec",
            isCustom = false
        )

        assertTrue(alarms().isEmpty())
    }

    @Test
    fun `scheduling the same course twice replaces its alarm instead of adding a second`() {
        val entry = entry(id = 15L)

        scheduler.scheduleReminder(entry, "Zyrtec", isCustom = false)
        scheduler.scheduleReminder(entry.copy(reminderTime = "21:15"), "Zyrtec", isCustom = false)

        val intent = shadowOf(alarms().single().pendingIntent).savedIntent
        assertEquals("21:15", intent.getStringExtra(MedicationReminderReceiver.EXTRA_REMINDER_TIME))
    }

    @Test
    fun `the same entry id for self and for a child keeps two separate alarms`() {
        scheduler.scheduleReminder(entry(id = 16L), "Zyrtec", isCustom = false)
        scheduler.scheduleReminder(entry(id = 16L, targetUid = "child-uid"), "Zyrtec", "Kai", isCustom = false)

        assertEquals(
            setOf(
                requestCode(null, 16L, MedicationReminderIdentity.Purpose.ALARM),
                requestCode("child-uid", 16L, MedicationReminderIdentity.Purpose.ALARM)
            ),
            alarms().map { shadowOf(it.pendingIntent).requestCode }.toSet()
        )
        assertEquals(
            setOf(null, "child-uid"),
            alarms().map { shadowOf(it.pendingIntent).savedIntent.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_UID) }.toSet()
        )
    }

    @Test
    fun `cancelling a reminder removes its alarm and snooze but leaves other courses`() {
        scheduler.scheduleReminder(entry(id = 17L), "Zyrtec", isCustom = false)
        snooze(17L)
        scheduler.scheduleReminder(entry(id = 18L), "Aerius", isCustom = false)
        assertEquals(3, alarms().size)

        scheduler.cancelReminder(17L, targetUid = null)

        val left = alarms().single()
        assertEquals(requestCode(null, 18L, MedicationReminderIdentity.Purpose.ALARM), shadowOf(left.pendingIntent).requestCode)
    }

    @Test
    fun `a reminder is planned at its time in Tallinn whatever zone the device is in`() {
        scheduler.scheduleReminder(entry(id = 20L, reminderTime = "08:00"), "Zyrtec", isCustom = false)

        val trigger = Instant.fromEpochMilliseconds(alarms().single().triggerAtMs)
        assertEquals(LocalTime(8, 0), trigger.toLocalDateTime(kotlinx.datetime.TimeZone.of("Europe/Tallinn")).time)
        assertNotEquals(LocalTime(8, 0), trigger.toLocalDateTime(kotlinx.datetime.TimeZone.of(DEVICE_ZONE)).time)
    }

    @Test
    fun `editing a course so it has no reminder or no further day removes its alarm`() {
        val entry = entry(id = 21L)
        scheduler.scheduleReminder(entry, "Zyrtec", isCustom = false)
        snooze(21L)
        scheduler.scheduleReminder(entry.copy(reminderEnabled = false), "Zyrtec", isCustom = false)
        assertTrue(alarms().isEmpty())

        scheduler.scheduleReminder(entry, "Zyrtec", isCustom = false)
        scheduler.scheduleReminder(
            entry.copy(startDate = DateUtils.daysAgo(10), endDate = DateUtils.daysAgo(1)),
            "Zyrtec",
            isCustom = false
        )
        assertTrue(alarms().isEmpty())
    }

    @Test
    fun `an adopted course is alarmed under its remote id, replacing an alarm under its Room id`() {
        val roomOnly = entry(id = 22L)
        scheduler.scheduleReminder(roomOnly, "Zyrtec", isCustom = false)

        scheduler.scheduleReminder(roomOnly.copy(remoteId = 900L), "Zyrtec", isCustom = false)
        scheduler.scheduleReminder(entry(id = 900L, reminderTime = "21:15"), "Zyrtec", isCustom = false)

        val pending = shadowOf(alarms().single().pendingIntent)
        assertEquals(requestCode(null, 900L, MedicationReminderIdentity.Purpose.ALARM), pending.requestCode)
        assertEquals(900L, pending.savedIntent.getLongExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, -1L))
        assertEquals("21:15", pending.savedIntent.getStringExtra(MedicationReminderReceiver.EXTRA_REMINDER_TIME))
    }

    @Test
    fun `cancelling an adopted course removes its alarm under both ids`() {
        scheduler.scheduleReminder(entry(id = 23L), "Zyrtec", isCustom = false)
        snooze(901L)
        scheduler.scheduleReminder(entry(id = 901L), "Zyrtec", isCustom = false)
        assertEquals(3, alarms().size)

        scheduler.cancelReminder(entry(id = 23L).copy(remoteId = 901L))

        assertTrue(alarms().isEmpty())
    }

    @Test
    fun `the scheduler plans, snoozes and advances from the injected clock`() {
        clock.now = clock.now + 400.days
        val entry = entry(id = 50L, reminderTime = "09:30")

        scheduler.scheduleReminder(entry, "Zyrtec", isCustom = false)
        val plannedAt = clock.millis()
        snooze(51L)

        val byCode = alarms().associate { shadowOf(it.pendingIntent).requestCode to it.triggerAtMs }
        val planned = byCode.getValue(requestCode(null, 50L, MedicationReminderIdentity.Purpose.ALARM))
        assertEquals(MedicationReminderScheduler.initialValidOccurrence(entry, plannedAt), planned)
        assertTrue("planned from the moved clock", planned > System.currentTimeMillis() + TimeUnit.DAYS.toMillis(399))
        assertEquals(
            clock.millis() + TimeUnit.MINUTES.toMillis(20),
            byCode.getValue(requestCode(null, 51L, MedicationReminderIdentity.Purpose.SNOOZE))
        )

        scheduler.cancelAndScheduleNext(entry, "Zyrtec", isCustom = false)

        val alarmCode = requestCode(null, 50L, MedicationReminderIdentity.Purpose.ALARM)
        val next = Instant.fromEpochMilliseconds(alarms().single { shadowOf(it.pendingIntent).requestCode == alarmCode }.triggerAtMs)
            .toLocalDateTime(DateUtils.APP_ZONE)
        assertEquals(clock.now.toLocalDateTime(DateUtils.APP_ZONE).date.plus(1, DateTimeUnit.DAY), next.date)
        assertEquals(LocalTime(9, 30), next.time)
    }

    @Test
    fun `after boot only enabled active courses get their alarms back, with the medication name`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val enabledId = insertEntry(entry(id = 0L, medicationId = medId))
        val childId = insertEntry(entry(id = 0L, medicationId = medId, targetUid = "child-uid"))
        profileStore().savePersonName("child-uid", "Kai")
        insertEntry(entry(id = 0L, medicationId = medId, reminderEnabled = false))
        insertEntry(entry(id = 0L, medicationId = medId, status = MedicationStatus.COMPLETED))

        receive(BootReminderReceiver(), Intent(Intent.ACTION_BOOT_COMPLETED))

        val byCode = alarms().associate { shadowOf(it.pendingIntent).requestCode to shadowOf(it.pendingIntent).savedIntent }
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
    fun `a clock change replans every alarm from the current time`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(id = 0L, medicationId = medId)
        val entryId = insertEntry(stored)
        scheduler.scheduleNextReminder(
            stored.copy(id = entryId), "Zyrtec", clock.millis() + TimeUnit.DAYS.toMillis(3),
            isCustom = false
        )
        assertTrue(alarms().single().triggerAtMs > clock.millis() + TimeUnit.DAYS.toMillis(2))

        receive(BootReminderReceiver(), Intent(Intent.ACTION_TIME_CHANGED))

        val alarm = alarms().single()
        assertEquals(requestCode(null, entryId, MedicationReminderIdentity.Purpose.ALARM), shadowOf(alarm.pendingIntent).requestCode)
        assertEquals(MedicationReminderScheduler.initialValidOccurrence(stored.copy(id = entryId), clock.millis()), alarm.triggerAtMs)
    }

    @Test
    fun `a time zone change replans every reminder, still in Tallinn time`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        insertEntry(entry(id = 0L, medicationId = medId, reminderTime = "08:00"))
        insertEntry(entry(id = 0L, medicationId = medId, reminderTime = "20:30", targetUid = "child-uid"))
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))

        receive(BootReminderReceiver(), Intent(Intent.ACTION_TIMEZONE_CHANGED))

        assertEquals(
            setOf(LocalTime(8, 0), LocalTime(20, 30)),
            alarms().map {
                Instant.fromEpochMilliseconds(it.triggerAtMs).toLocalDateTime(kotlinx.datetime.TimeZone.of("Europe/Tallinn")).time
            }.toSet()
        )
    }

    @Test
    fun `a zone change shortly after a delivered reminder does not deliver it again`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val tenMinutesAgo = java.time.LocalTime.now(java.time.ZoneId.of("Europe/Tallinn")).minusMinutes(10)
        val stored = entry(id = 0L, medicationId = medId, startDate = DateUtils.daysAgo(2))
            .copy(reminderTime = "%02d:%02d".format(tenMinutesAgo.hour, tenMinutesAgo.minute))
        val entryId = insertEntry(stored)
        val fired = fireableAlarmFor(stored.copy(id = entryId))
        assertTrue(fired.triggerMs < clock.millis())
        receive(MedicationReminderReceiver(), fired.intent)
        assertEquals(1, shadowOf(notificationManager).allNotifications.size)

        receive(BootReminderReceiver(), Intent(Intent.ACTION_TIMEZONE_CHANGED))

        assertTrue(alarms().single().triggerAtMs > clock.millis())
    }

    @Test
    fun `after boot an adopted course keeps one alarm, under its remote id`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(id = 0L, medicationId = medId).copy(remoteId = 902L)
        val entryId = insertEntry(stored)
        scheduler.scheduleReminder(stored.copy(id = entryId, remoteId = null), "Zyrtec", isCustom = false)

        receive(BootReminderReceiver(), Intent(Intent.ACTION_BOOT_COMPLETED))

        val pending = shadowOf(alarms().single().pendingIntent)
        assertEquals(requestCode(null, 902L, MedicationReminderIdentity.Purpose.ALARM), pending.requestCode)
        assertEquals(902L, pending.savedIntent.getLongExtra(MedicationReminderReceiver.EXTRA_REMOTE_ID, -1L))
    }

    @Test
    fun `an exact-alarm grant replans the inexact reminders as exact`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        insertEntry(entry(id = 0L, medicationId = medId))
        receive(BootReminderReceiver(), Intent(Intent.ACTION_BOOT_COMPLETED))
        assertTrue("inexact while denied", alarms().single().windowLengthMs != 0L)

        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        receive(BootReminderReceiver(), Intent(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED))

        val alarm = alarms().single()
        assertEquals("exact after the grant", 0L, alarm.windowLengthMs)
        assertTrue(alarm.isAllowWhileIdle)
    }

    @Test
    fun `the boot receiver ignores any other action`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        insertEntry(entry(id = 0L, medicationId = medId))

        listOf(
            Intent(Intent.ACTION_POWER_CONNECTED),
            Intent("android.intent.action.QUICKBOOT_POWERON").setClass(app, BootReminderReceiver::class.java),
            Intent("com.htc.intent.action.QUICKBOOT_POWERON").setClass(app, BootReminderReceiver::class.java),
            Intent().setClass(app, BootReminderReceiver::class.java)
        ).forEach { intent ->
            val receiver = BootReminderReceiver()
            attachPendingResult(receiver)
            receiver.onReceive(app, intent)

            assertFalse(intent.toString(), shadowOf(receiver).wentAsync())
        }
        assertTrue(alarms().isEmpty())
    }

    @Test
    fun `a fired alarm posts the notification and schedules the next occurrence`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(id = 0L, medicationId = medId)
        val entryId = insertEntry(stored)
        val fired = fireableAlarmFor(stored.copy(id = entryId))

        receive(MedicationReminderReceiver(), fired.intent)

        val notifications = shadowOf(notificationManager).allNotifications
        assertEquals(1, notifications.size)
        assertNotNull(
            shadowOf(notificationManager).getNotification(
                requestCode(null, entryId, MedicationReminderIdentity.Purpose.NOTIFICATION)
            )
        )
        val next = alarms().single()
        assertTrue(next.triggerAtMs > fired.triggerMs)
        assertEquals(
            MedicationReminderScheduler.nextValidOccurrenceAfterTrigger(stored.copy(id = entryId), fired.triggerMs, clock.millis()),
            next.triggerAtMs
        )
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
    fun `alarms and snoozes carry the custom-name flag`() {
        scheduler.scheduleReminder(entry(id = 31L), "Oma segu", isCustom = true)
        assertTrue(shadowOf(alarms().single().pendingIntent).savedIntent.getBooleanExtra(MedicationReminderReceiver.EXTRA_IS_CUSTOM, false))
        val fired = alarms().single()
        alarmManager.cancel(fired.pendingIntent)
        receive(MedicationReminderReceiver(), shadowOf(fired.pendingIntent).savedIntent)
        val next = alarms().single()
        assertTrue(next.triggerAtMs > fired.triggerAtMs)
        assertTrue(shadowOf(next.pendingIntent).savedIntent.getBooleanExtra(MedicationReminderReceiver.EXTRA_IS_CUSTOM, false))
        scheduler.scheduleReminder(entry(id = 31L), "Zyrtec", isCustom = false)
        assertFalse(shadowOf(alarms().single().pendingIntent).savedIntent.getBooleanExtra(MedicationReminderReceiver.EXTRA_IS_CUSTOM, true))

        clockAtTallinnNoon()
        MedicationReminderReceiver().onReceive(
            app,
            Intent(app, MedicationReminderReceiver::class.java).apply {
                action = MedicationReminderReceiver.ACTION_DISMISSED
                putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, 32L)
                putExtra(MedicationReminderReceiver.EXTRA_MED_NAME, "Oma segu")
                putExtra(MedicationReminderReceiver.EXTRA_IS_CUSTOM, true)
            }
        )
        val snoozeCode = requestCode(null, 32L, MedicationReminderIdentity.Purpose.SNOOZE)
        val snooze = alarms().single { shadowOf(it.pendingIntent).requestCode == snoozeCode }
        assertTrue(shadowOf(snooze.pendingIntent).savedIntent.getBooleanExtra(MedicationReminderReceiver.EXTRA_IS_CUSTOM, false))
    }

    @Test
    fun `dismissing the notification snoozes it for twenty minutes`() {
        clockAtTallinnNoon()
        MedicationReminderReceiver().onReceive(
            app,
            Intent(app, MedicationReminderReceiver::class.java).apply {
                action = MedicationReminderReceiver.ACTION_DISMISSED
                putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, 19L)
                putExtra(MedicationReminderReceiver.EXTRA_MED_NAME, "Zyrtec")
                putExtra(MedicationReminderReceiver.EXTRA_TARGET_UID, "child-uid")
            }
        )

        val snooze = alarms().single()
        val pending = shadowOf(snooze.pendingIntent)
        assertEquals(requestCode("child-uid", 19L, MedicationReminderIdentity.Purpose.SNOOZE), pending.requestCode)
        assertTrue(pending.savedIntent.getBooleanExtra(MedicationReminderReceiver.EXTRA_IS_SNOOZE, false))
        assertEquals("Zyrtec", pending.savedIntent.getStringExtra(MedicationReminderReceiver.EXTRA_MED_NAME))
        assertEquals("child-uid", pending.savedIntent.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_UID))
        assertEquals(clock.millis() + TimeUnit.MINUTES.toMillis(20), snooze.triggerAtMs)
    }

    @Test
    fun `a snooze is an exact wake-up alarm that fires in Doze`() {
        snooze(23L)

        val snooze = alarms().single()
        assertEquals(AlarmManager.RTC_WAKEUP, snooze.getType())
        assertEquals("exact alarm", 0L, snooze.windowLengthMs)
        assertTrue(snooze.isAllowWhileIdle)
    }

    @Test
    fun `without the exact-alarm grant a snooze is inexact but still fires in Doze`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)

        snooze(24L)

        val snooze = alarms().single()
        assertEquals(AlarmManager.RTC_WAKEUP, snooze.getType())
        assertTrue("inexact alarm", snooze.windowLengthMs != 0L)
        assertTrue("still fires in Doze", snooze.isAllowWhileIdle)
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
        snooze(entryId)
        val snoozeCode = requestCode(null, entryId, MedicationReminderIdentity.Purpose.SNOOZE)
        assertTrue(alarms().any { shadowOf(it.pendingIntent).requestCode == snoozeCode })

        val takenIntent = shadowOf(posted.actions.single().actionIntent).savedIntent
        assertEquals(MedicationReminderReceiver.ACTION_TAKEN, takenIntent.action)
        val today = DateUtils.today()
        receive(MedicationReminderReceiver(), takenIntent)
        assumeTrue("crossed midnight in Tallinn", today == DateUtils.today())

        assertNotNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, today, null) })
        assertTrue(alarms().none { shadowOf(it.pendingIntent).requestCode == snoozeCode })
        assertNull(shadowOf(notificationManager).getNotification(notificationCode))
        assertEquals(1, alarms().size)
    }

    @Test
    fun `an adopted course's reminder is shown under its remote id and its taken action logs the Room course`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(id = 0L, medicationId = medId).copy(remoteId = 903L)
        val entryId = insertEntry(stored)
        receive(MedicationReminderReceiver(), fireableAlarmFor(stored.copy(id = entryId)).intent)
        val posted = shadowOf(notificationManager).getNotification(
            requestCode(null, 903L, MedicationReminderIdentity.Purpose.NOTIFICATION)
        )
        assertNotNull(posted)

        val today = DateUtils.today()
        receive(MedicationReminderReceiver(), shadowOf(posted.actions.single().actionIntent).savedIntent)
        assumeTrue("crossed midnight in Tallinn", today == DateUtils.today())

        assertNotNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, today, null) })
    }

    @Test
    fun `with the sync roles in koin, the taken action also uploads today's fact through them`() {
        val roles = FakeSyncRoles().apply { currentUid.value = "own-uid" }
        loadKoinModules(module {
            single { roles } binds arrayOf(SyncAuthState::class, LinkedChildrenData::class, MedicationRemoteWrites::class, AccountCommands::class)
        })
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(id = 0L, medicationId = medId).copy(remoteId = 905L)
        val entryId = insertEntry(stored)
        receive(MedicationReminderReceiver(), fireableAlarmFor(stored.copy(id = entryId)).intent)
        val posted = shadowOf(notificationManager).getNotification(
            requestCode(null, 905L, MedicationReminderIdentity.Purpose.NOTIFICATION)
        )
        assertNotNull(posted)

        val today = DateUtils.today()
        receive(MedicationReminderReceiver(), shadowOf(posted.actions.single().actionIntent).savedIntent)
        assumeTrue("crossed midnight in Tallinn", today == DateUtils.today())

        assertEquals("own-uid", runBlocking { dao().getMedicationTakenLogForDate(entryId, today, null) }?.takenByUid)
        val upload = roles.calls.single { it.name == "uploadMedicationTakenLogAwait" }
        assertEquals("own-uid", upload.args[0])
        assertEquals(905L, (upload.args[1] as MedicationTakenLog).medicationEntryId)
        assertFalse(roles.writeRejected.value)
    }

    @Test
    fun `a taken action from a synced course's alarm logs the adopted Room course`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(id = 0L, medicationId = medId).copy(remoteId = 904L)
        val entryId = insertEntry(stored)
        receive(MedicationReminderReceiver(), fireableAlarmFor(entry(id = 904L, medicationId = medId)).intent)
        val posted = shadowOf(notificationManager).getNotification(
            requestCode(null, 904L, MedicationReminderIdentity.Purpose.NOTIFICATION)
        )
        assertNotNull(posted)

        val today = DateUtils.today()
        receive(MedicationReminderReceiver(), shadowOf(posted.actions.single().actionIntent).savedIntent)
        assumeTrue("crossed midnight in Tallinn", today == DateUtils.today())

        assertNotNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, today, null) })
    }

    @Test
    fun `a taken action from a synced alarm logs the course adopted by medication and start and uploads under the synced id`() {
        val roles = FakeSyncRoles().apply { currentUid.value = "own-uid" }
        loadKoinModules(module {
            single { roles } binds arrayOf(SyncAuthState::class, LinkedChildrenData::class, MedicationRemoteWrites::class, AccountCommands::class)
        })
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(id = 0L, medicationId = medId).copy(remoteId = 77L)
        val entryId = insertEntry(stored)
        receive(MedicationReminderReceiver(), fireableAlarmFor(entry(id = 906L, medicationId = medId).copy(remoteId = 906L)).intent)
        val posted = shadowOf(notificationManager).getNotification(
            requestCode(null, 906L, MedicationReminderIdentity.Purpose.NOTIFICATION)
        )
        assertNotNull(posted)

        val today = DateUtils.today()
        receive(MedicationReminderReceiver(), shadowOf(posted.actions.single().actionIntent).savedIntent)
        assumeTrue("crossed midnight in Tallinn", today == DateUtils.today())

        assertNotNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, today, null) })
        val upload = roles.calls.single { it.name == "uploadMedicationTakenLogAwait" }
        assertEquals(906L, (upload.args[1] as MedicationTakenLog).medicationEntryId)
    }

    @Test
    fun `a taken action from a synced alarm of a custom medication adopted by name logs the adopted course`() {
        val roles = FakeSyncRoles().apply { currentUid.value = "own-uid" }
        loadKoinModules(module {
            single { roles } binds arrayOf(SyncAuthState::class, LinkedChildrenData::class, MedicationRemoteWrites::class, AccountCommands::class)
        })
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Mixed", isCustom = true)) }
        val entryId = insertEntry(entry(id = 0L, medicationId = medId).copy(remoteId = 77L))
        val synced = entry(id = 907L, medicationId = 5_000_000L).copy(remoteId = 907L)
        receive(MedicationReminderReceiver(), fireableAlarmFor(synced, "Mixed", isCustom = true).intent)
        val posted = shadowOf(notificationManager).getNotification(
            requestCode(null, 907L, MedicationReminderIdentity.Purpose.NOTIFICATION)
        )
        assertNotNull(posted)

        val today = DateUtils.today()
        receive(MedicationReminderReceiver(), shadowOf(posted.actions.single().actionIntent).savedIntent)
        assumeTrue("crossed midnight in Tallinn", today == DateUtils.today())

        assertNotNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, today, null) })
        val upload = roles.calls.single { it.name == "uploadMedicationTakenLogAwait" }
        assertEquals(907L, (upload.args[1] as MedicationTakenLog).medicationEntryId)
    }

    @Test
    fun `a synced alarm of a custom medication adopted by name and taken today stays silent`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Mixed", isCustom = true)) }
        val entryId = insertEntry(entry(id = 0L, medicationId = medId).copy(remoteId = 77L))
        val today = DateUtils.today()
        runBlocking { dao().insertMedicationTakenLog(MedicationTakenLog(medicationEntryId = entryId, date = today)) }

        val synced = entry(id = 908L, medicationId = 5_000_000L).copy(remoteId = 908L)
        receive(MedicationReminderReceiver(), fireableAlarmFor(synced, "Mixed", isCustom = true).intent)
        assumeTrue("crossed midnight in Tallinn", today == DateUtils.today())

        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
    }

    @Test
    fun `a synced alarm for a course adopted by medication and start and taken today stays silent`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val entryId = insertEntry(entry(id = 0L, medicationId = medId).copy(remoteId = 77L))
        val today = DateUtils.today()
        runBlocking { dao().insertMedicationTakenLog(MedicationTakenLog(medicationEntryId = entryId, date = today)) }

        receive(MedicationReminderReceiver(), fireableAlarmFor(entry(id = 906L, medicationId = medId).copy(remoteId = 906L)).intent)
        assumeTrue("crossed midnight in Tallinn", today == DateUtils.today())

        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
    }

    @Test
    fun `an alarm for a course whose reminder was turned off stays silent and stops`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(id = 0L, medicationId = medId, reminderEnabled = false)
        val entryId = insertEntry(stored)
        val fired = fireableAlarmFor(stored.copy(id = entryId, reminderEnabled = true))

        receive(MedicationReminderReceiver(), fired.intent)

        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
        assertTrue(alarms().isEmpty())
    }

    @Test
    fun `an alarm left behind by an unlinked child stays silent and stops`() {
        val fired = fireableAlarmFor(entry(id = 41L, targetUid = "gone-child"))

        receive(MedicationReminderReceiver(), fired.intent)

        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
        assertTrue(alarms().isEmpty())
    }

    @Test
    fun `a linked child's synced course without a Room copy yet is still shown and advanced`() {
        profileStore().savePersonType("child-uid", "child")
        val fired = fireableAlarmFor(entry(id = 42L, targetUid = "child-uid"))

        receive(MedicationReminderReceiver(), fired.intent)

        assertNotNull(
            shadowOf(notificationManager).getNotification(requestCode("child-uid", 42L, MedicationReminderIdentity.Purpose.NOTIFICATION))
        )
        assertTrue(alarms().single().triggerAtMs > fired.triggerMs)
    }

    @Test
    fun `a dismissed reminder is snoozed at most three times`() {
        clockAtTallinnNoon()
        val today = DateUtils.today(clock)
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(id = 0L, medicationId = medId)
        val entryId = insertEntry(stored)
        receive(MedicationReminderReceiver(), fireableAlarmFor(stored.copy(id = entryId)).intent)
        val notificationCode = requestCode(null, entryId, MedicationReminderIdentity.Purpose.NOTIFICATION)
        val snoozeCode = requestCode(null, entryId, MedicationReminderIdentity.Purpose.SNOOZE)

        repeat(MedicationReminderScheduler.MAX_SNOOZES) { done ->
            val posted = shadowOf(notificationManager).getNotification(notificationCode)
            assertNotNull("showing ${done + 1}", posted)
            MedicationReminderReceiver().onReceive(app, shadowOf(posted.deleteIntent).savedIntent)
            val snooze = alarms().single { shadowOf(it.pendingIntent).requestCode == snoozeCode }
            val intent = shadowOf(snooze.pendingIntent).savedIntent
            assertEquals(done + 1, intent.getIntExtra(MedicationReminderReceiver.EXTRA_SNOOZE_COUNT, 0))
            assertEquals(today, intent.getStringExtra(MedicationReminderReceiver.EXTRA_DOSE_DAY))
            alarmManager.cancel(snooze.pendingIntent)
            notificationManager.cancelAll()
            receive(MedicationReminderReceiver(), intent)
        }

        val last = shadowOf(notificationManager).getNotification(notificationCode)
        assertNotNull(last)
        MedicationReminderReceiver().onReceive(app, shadowOf(last.deleteIntent).savedIntent)
        assertTrue(alarms().none { shadowOf(it.pendingIntent).requestCode == snoozeCode })
    }

    @Test
    fun `a reminder dismissed too close to midnight is not snoozed into the next day`() {
        clock.now = clock.now.toLocalDateTime(DateUtils.APP_ZONE).date.atTime(23, 45).toInstant(DateUtils.APP_ZONE)

        assertFalse(scheduler.snoozeReminder(shown(25L)))
        assertTrue(alarms().isEmpty())
    }

    @Test
    fun `a dismiss intent of an older build still snoozes, by its trigger's day when it has one`() {
        clockAtTallinnNoon()
        fun legacyDismiss(entryId: Long) = Intent(app, MedicationReminderReceiver::class.java).apply {
            action = MedicationReminderReceiver.ACTION_DISMISSED
            putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, entryId)
            putExtra(MedicationReminderReceiver.EXTRA_MED_NAME, "Zyrtec")
            putExtra(MedicationReminderReceiver.EXTRA_IS_CUSTOM, false)
            putExtra(MedicationReminderReceiver.EXTRA_NOTES, "")
            putExtra(MedicationReminderReceiver.EXTRA_TARGET_UID, null as String?)
            putExtra(MedicationReminderReceiver.EXTRA_TARGET_NAME, "Mari")
            putExtra(MedicationReminderReceiver.EXTRA_REMOTE_ID, 950L)
        }

        MedicationReminderReceiver().onReceive(app, legacyDismiss(26L))
        val snooze = shadowOf(alarms().single().pendingIntent).savedIntent
        assertEquals(1, snooze.getIntExtra(MedicationReminderReceiver.EXTRA_SNOOZE_COUNT, 0))
        assertEquals(DateUtils.today(clock), snooze.getStringExtra(MedicationReminderReceiver.EXTRA_DOSE_DAY))
        assertEquals(950L, snooze.getLongExtra(MedicationReminderReceiver.EXTRA_REMOTE_ID, -1L))

        MedicationReminderReceiver().onReceive(
            app,
            legacyDismiss(27L).putExtra(MedicationReminderReceiver.EXTRA_TRIGGER_MS, clock.millis() - TimeUnit.DAYS.toMillis(1))
        )
        assertEquals(1, alarms().size)
    }

    @Test
    fun `a snooze of a course adopted by medication and start finds the course`() {
        clockAtTallinnNoon()
        val today = DateUtils.today(clock)
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val entryId = insertEntry(entry(id = 0L, medicationId = medId).copy(remoteId = 77L))
        receive(MedicationReminderReceiver(), fireableAlarmFor(entry(id = 906L, medicationId = medId).copy(remoteId = 906L)).intent)
        val notificationCode = requestCode(null, 906L, MedicationReminderIdentity.Purpose.NOTIFICATION)
        val posted = shadowOf(notificationManager).getNotification(notificationCode)
        assertNotNull(posted)
        MedicationReminderReceiver().onReceive(app, shadowOf(posted.deleteIntent).savedIntent)
        val snoozeCode = requestCode(null, 906L, MedicationReminderIdentity.Purpose.SNOOZE)
        val snoozeIntent = shadowOf(alarms().single { shadowOf(it.pendingIntent).requestCode == snoozeCode }.pendingIntent).savedIntent
        assertEquals(medId, snoozeIntent.getLongExtra(MedicationReminderReceiver.EXTRA_MEDICATION_ID, -1L))
        assertEquals(DateUtils.daysAgo(1), snoozeIntent.getStringExtra(MedicationReminderReceiver.EXTRA_START_DATE))

        notificationManager.cancelAll()
        receive(MedicationReminderReceiver(), snoozeIntent)
        val snoozed = shadowOf(notificationManager).getNotification(notificationCode)
        assertNotNull(snoozed)
        receive(MedicationReminderReceiver(), shadowOf(snoozed.actions.single().actionIntent).savedIntent)
        assertNotNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, today, null) })

        notificationManager.cancelAll()
        receive(MedicationReminderReceiver(), snoozeIntent)
        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
    }

    @Test
    fun `a snooze delivered after its dose day stays silent`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(id = 0L, medicationId = medId, startDate = DateUtils.daysAgo(3))
        val entryId = insertEntry(stored)
        val late = Intent(app, MedicationReminderReceiver::class.java)
            .putReminderPayload(shown(entryId, doseDay = DateUtils.daysAgo(1), snoozeCount = 1).copy(medicationId = medId, startDate = stored.startDate))

        receive(MedicationReminderReceiver(), late)

        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
        assertTrue(alarms().isEmpty())
    }

    @Test
    fun `a taken tap after midnight marks the dose day and leaves the next day's dose open`() {
        clockAtTallinnNoon()
        val doseDay = DateUtils.today(clock)
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val stored = entry(id = 0L, medicationId = medId, startDate = DateUtils.daysAgo(3))
        val entryId = insertEntry(stored)
        val fired = fireableAlarmFor(stored.copy(id = entryId))
        receive(MedicationReminderReceiver(), fired.intent)
        val notificationCode = requestCode(null, entryId, MedicationReminderIdentity.Purpose.NOTIFICATION)
        val takenIntent = shadowOf(shadowOf(notificationManager).getNotification(notificationCode).actions.single().actionIntent).savedIntent
        assertEquals(doseDay, takenIntent.getStringExtra(MedicationReminderReceiver.EXTRA_DOSE_DAY))

        clock.now = LocalDate.parse(doseDay).plus(1, DateTimeUnit.DAY).atTime(0, 5).toInstant(DateUtils.APP_ZONE)
        val nextDay = DateUtils.today(clock)
        receive(MedicationReminderReceiver(), takenIntent)

        assertNotNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, doseDay, null) })
        assertNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, nextDay, null) })
        notificationManager.cancelAll()
        receive(MedicationReminderReceiver(), fired.intent)
        assertNotNull(shadowOf(notificationManager).getNotification(notificationCode))
    }

    @Test
    fun `a taken intent of an older build without a dose day marks today`() {
        val medId = runBlocking { dao().insertMedication(MedicationRecord(name = "Zyrtec")) }
        val entryId = insertEntry(entry(id = 0L, medicationId = medId, startDate = DateUtils.daysAgo(3)))
        val legacyTaken = Intent(app, MedicationReminderReceiver::class.java).apply {
            action = MedicationReminderReceiver.ACTION_TAKEN
            putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, entryId)
        }

        receive(MedicationReminderReceiver(), legacyTaken)

        assertNotNull(runBlocking { dao().getMedicationTakenLogForDate(entryId, DateUtils.today(clock), null) })
    }

    @Test
    fun `re-arming a course to fire again today drops its pending snooze, a re-arm for tomorrow keeps it`() {
        val entry = entry(id = 28L, reminderTime = "08:00")
        assertTrue(snooze(28L))
        val snoozeCode = requestCode(null, 28L, MedicationReminderIdentity.Purpose.SNOOZE)

        scheduler.scheduleReminder(entry, "Zyrtec", isCustom = false)
        assertTrue("next 08:00 is tomorrow", alarms().any { shadowOf(it.pendingIntent).requestCode == snoozeCode })

        scheduler.scheduleReminder(entry.copy(reminderTime = "18:00"), "Zyrtec", isCustom = false)
        assertTrue("18:00 today", alarms().none { shadowOf(it.pendingIntent).requestCode == snoozeCode })
    }

    private class FiredAlarm(val intent: Intent, val triggerMs: Long)

    private fun fireableAlarmFor(entry: MedicationEntry, medicationName: String = "Zyrtec", isCustom: Boolean = false): FiredAlarm {
        scheduler.scheduleReminder(entry, medicationName, isCustom = isCustom)
        val alarm = alarms().single()
        val intent = shadowOf(alarm.pendingIntent).savedIntent
        alarmManager.cancel(alarm.pendingIntent)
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

    private fun TestClock.millis(): Long = now.toEpochMilliseconds()

    private fun clockAtTallinnNoon() {
        clock.now = clock.now.toLocalDateTime(DateUtils.APP_ZONE).date.atTime(12, 0).toInstant(DateUtils.APP_ZONE)
    }

    private fun snooze(entryId: Long): Boolean {
        clockAtTallinnNoon()
        return scheduler.snoozeReminder(shown(entryId))
    }

    private fun shown(entryId: Long, doseDay: String? = null, snoozeCount: Int = 0) = ReminderPayload(
        entryId = entryId,
        medicationId = 7L,
        medicationName = "Zyrtec",
        notes = "",
        triggerMillis = clock.millis(),
        targetUid = null,
        targetName = null,
        isSnooze = snoozeCount > 0,
        reminderType = ReminderType.DAYS,
        reminderTime = "08:00",
        intervalDays = 1,
        weekdays = "",
        startDate = DateUtils.daysAgo(1),
        endDate = null,
        remoteId = null,
        doseDay = doseDay,
        snoozeCount = snoozeCount
    )

    private fun alarms(): List<ShadowAlarmManager.ScheduledAlarm> = shadowOf(alarmManager).scheduledAlarms

    private fun dao() = GlobalContext.get().get<DiaryDatabase>().diaryDao()

    private fun profileStore(): UserProfileStore = GlobalContext.get().get()

    private fun insertEntry(entry: MedicationEntry): Long = runBlocking { dao().insertMedicationEntry(entry) }

    private fun requestCode(targetUid: String?, entryId: Long, purpose: MedicationReminderIdentity.Purpose) =
        MedicationReminderIdentity.id(targetUid, entryId, purpose)

    private companion object {
        const val DEVICE_ZONE = "America/New_York"
    }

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
