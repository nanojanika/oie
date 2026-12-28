package ee.nano.notification

import android.app.AlarmManager
import ee.nano.testsupport.today
import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.UserProfileStore
import ee.nano.data.local.keyValueStore
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import ee.nano.domain.model.SyncState
import ee.nano.domain.sync.OwnCollection
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OwnCourseIdentity
import ee.nano.sync.PersonCourseDeletions
import ee.nano.testsupport.FakeLocalDataWipe
import ee.nano.testsupport.FakeMedicationRepository
import kotlinx.coroutines.sync.Mutex
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.startReceiverGraph
import ee.nano.testsupport.stopReceiverGraph
import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import ee.nano.testsupport.pendingIntent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.io.File
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ReminderSyncManagerRolesTest {

    private lateinit var app: Application
    private val roles = FakeSyncRoles()
    private val medications = FakeMedicationRepository()
    private var replans = 0
    private var replanSucceeds = true
    private val cancelled = mutableListOf<MedicationEntry>()
    private val scheduledIds = mutableListOf<Long>()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        startReceiverGraph(app)
        app.getSharedPreferences(ExactAlarmGrant.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        File(app.noBackupFilesDir, "reminders_planned_on_this_install").delete()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After
    fun tearDown() {
        stopReceiverGraph()
    }

    @Test
    fun `own, child and dependent courses are each adopted under their own subject`() = runTest {
        roles.currentUid.value = "parent"
        roles.ownerNicknameValue = "Ema"
        roles.remoteOwnMedicationRecords.value = listOf(record(1L, "Zyrtec"))
        roles.remoteOwnMedicationEntries.value = listOf(course(id = 11L, medicationId = 1L))
        roles.linkedChildren.value = listOf(LinkedChild("child", "Laps", "🦊", 0))
        roles.childrenMedicationRecords.value = mapOf("child" to listOf(record(2L, "Aerius")))
        roles.childrenMedicationEntries.value = mapOf("child" to listOf(course(id = 22L, medicationId = 2L)))
        roles.dependents.value = listOf(DependentPerson(id = "dep", nickname = "Vanaema", avatar = "👵", colorIndex = 1))
        roles.dependentMedicationRecords.value = mapOf("dep" to listOf(record(3L, "Telfast")))
        roles.dependentMedicationEntries.value = mapOf("dep" to listOf(course(id = 33L, medicationId = 3L)))

        manager().start()
        runCurrent()

        assertEquals(3, medications.entries.size)
        assertEquals(
            mapOf(11L to null, 22L to "child", 33L to "dep"),
            medications.entries.associate { it.remoteId to it.targetUid },
        )
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
        assertEquals(
            setOf("Ema", "Laps", "Vanaema"),
            alarms.map { shadowOf(it.pendingIntent).savedIntent.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_NAME) }.toSet(),
        )
    }

    @Test
    fun `a resync reads the roles' current values`() = runTest {
        val manager = manager()
        roles.currentUid.value = "parent"
        roles.remoteOwnMedicationRecords.value = listOf(record(1L, "Zyrtec"))
        roles.remoteOwnMedicationEntries.value = listOf(course(id = 11L, medicationId = 1L))

        manager.resyncAll()
        runCurrent()

        assertEquals(listOf(null), medications.entries.map { it.targetUid })
    }

    @Test
    fun `the first start on an install plans every Room reminder once, a later start does not`() = runTest {
        manager().start()
        runCurrent()
        assertEquals(1, replans)
        assertTrue(InstallReplanMarker.isDone(app))

        manager().start()
        runCurrent()
        assertEquals(1, replans)
    }

    @Test
    fun `a first-start replan that could not open the database is tried again at the next start`() = runTest {
        replanSucceeds = false
        manager().start()
        runCurrent()
        assertFalse(InstallReplanMarker.isDone(app))

        replanSucceeds = true
        manager().start()
        runCurrent()
        assertEquals(2, replans)
        assertTrue(InstallReplanMarker.isDone(app))
    }

    @Test
    fun `an alarm set before the first start does not hide it`() = runTest {
        ExactAlarmGrant.record(app, allowed = true)
        manager().start()
        runCurrent()
        assertEquals(1, replans)
    }

    @Test
    fun `the owner's sweep leaves Room rows to the deletion sweep, whether or not the server confirmed the list`() = runTest {
        val collections = MutableStateFlow<Map<String, OwnCollection>>(emptyMap())
        roles.currentUid.value = "me"
        medications.insertMedicationWithFreshId(record(1L, "Zyrtec"))
        val adopted = medications.insertMedicationEntryWithFreshId(course(id = 501L, medicationId = 1L).copy(remoteId = 77L, syncState = SyncState.SYNCED))

        manager(collections).start()
        runCurrent()
        collections.value = mapOf("medicationEntries" to OwnCollection(emptySet(), fromServer = true))
        runCurrent()

        assertEquals(listOf(adopted.id), medications.entries.map { it.id })
    }

    @Test
    fun `a Room copy edited here and not sent is armed instead of the synced copy`() = runTest {
        roles.currentUid.value = "me"
        roles.remoteOwnMedicationRecords.value = listOf(record(1L, "Zyrtec"))
        roles.remoteOwnMedicationEntries.value = listOf(course(id = 11L, medicationId = 1L).copy(updatedAt = 10L))
        medications.insertMedicationWithFreshId(record(1L, "Zyrtec"))
        medications.insertMedicationEntryWithFreshId(
            course(id = 600L, medicationId = 1L).copy(remoteId = 11L, reminderEnabled = false, syncState = SyncState.PENDING, updatedAt = 20L)
        )

        manager().start()
        runCurrent()

        assertTrue("the edit turned the reminder off", shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.isEmpty())
    }

    @Test
    fun `a child's course deleted on another device arms nothing at the next boot re-plan`() = runTest {
        childWithCourse()
        val lock = Mutex()
        val deletions = PersonCourseDeletions(backgroundScope, FakeLocalDataWipe(medications = medications), medications, scheduler(), lock)
        manager(personCourses = deletions.courses, lock = lock).start()
        runCurrent()
        val adopted = medications.entries.single()
        assertEquals(1, alarms().size)

        val registration = Any()
        deletions.note("child", registration, fromServer = true, docs = mapOf(22L to OwnCourseIdentity(22L, adopted.createdAt, adopted.startDate, "Aerius")))
        roles.childrenMedicationEntries.value = mapOf("child" to emptyList())
        deletions.note("child", registration, fromServer = true, docs = emptyMap())
        runCurrent()
        scheduler().rescheduleAllRemindersAndAwait()

        assertTrue(medications.entries.isEmpty())
        assertTrue(alarms().isEmpty())
    }

    @Test
    fun `a person's course its latest server list lacks is neither adopted nor armed`() = runTest {
        childWithCourse()
        manager(personCourses = MutableStateFlow(mapOf("child" to OwnCollection(emptySet(), fromServer = true)))).start()
        runCurrent()

        assertTrue(medications.entries.isEmpty())
        assertTrue(alarms().isEmpty())
    }

    @Test
    fun `the owner's course its latest own server list lacks is neither adopted nor armed, and is once the list has it`() = runTest {
        roles.currentUid.value = "parent"
        roles.remoteOwnMedicationRecords.value = listOf(record(1L, "Zyrtec"))
        roles.remoteOwnMedicationEntries.value = listOf(course(id = 11L, medicationId = 1L))
        val ownCourses = MutableStateFlow(mapOf("medicationEntries" to OwnCollection(emptySet(), fromServer = true)))

        manager(ownCollections = ownCourses).start()
        runCurrent()
        assertTrue(medications.entries.isEmpty())
        assertTrue(alarms().isEmpty())

        ownCourses.value = mapOf("medicationEntries" to OwnCollection(setOf(11L), fromServer = true))
        runCurrent()
        assertEquals(listOf(11L to null), medications.entries.map { it.remoteId to it.targetUid })
        assertEquals(listOf(11L), scheduledIds.distinct())
        assertEquals(1, alarms().size)
    }

    @Test
    fun `a person's stale alarm waits on a cache list and is cancelled, alarm only, without one`() = runTest {
        roles.linkedChildren.value = listOf(LinkedChild("child", "Laps", "🦊", 0))
        roles.childrenMedicationEntries.value = mapOf("child" to emptyList())
        medications.insertMedicationWithFreshId(record(2L, "Aerius"))
        val copy = medications.insertMedicationEntryWithFreshId(course(id = 501L, medicationId = 2L).copy(remoteId = 77L, targetUid = "child"))
        val courses = MutableStateFlow(mapOf("child" to OwnCollection(emptySet(), fromServer = false)))

        manager(personCourses = courses).start()
        runCurrent()
        assertTrue("a cache list proves nothing", cancelled.isEmpty())

        courses.value = emptyMap()
        runCurrent()
        assertEquals(listOf(copy.id), cancelled.map { it.id })
        assertEquals(listOf(copy.id), medications.entries.map { it.id })
    }

    @Test
    fun `a kept copy whose document the account deletion deleted keeps its alarm, another stale one is cancelled`() = runTest {
        roles.linkedChildren.value = listOf(LinkedChild("child", "Laps", "🦊", 0))
        roles.childrenMedicationEntries.value = mapOf("child" to emptyList())
        medications.insertMedicationWithFreshId(record(2L, "Aerius"))
        medications.insertMedicationEntryWithFreshId(course(id = 501L, medicationId = 2L).copy(remoteId = 77L, targetUid = "child"))
        val stale = medications.insertMedicationEntryWithFreshId(course(id = 502L, medicationId = 2L).copy(remoteId = 78L, targetUid = "child"))
        val courses = MutableStateFlow(mapOf("child" to OwnCollection(emptySet(), fromServer = true)))

        manager(personCourses = courses, deletedByAccountDeletion = { person, id -> person == "child" && id == 77L }).start()
        runCurrent()

        assertEquals(listOf(stale.id), cancelled.map { it.id })
    }

    @Test
    fun `a pending copy the server list lacks keeps its alarm, since it goes back to the server`() = runTest {
        roles.linkedChildren.value = listOf(LinkedChild("child", "Laps", "🦊", 0))
        roles.childrenMedicationEntries.value = mapOf("child" to emptyList())
        medications.insertMedicationWithFreshId(record(2L, "Aerius"))
        medications.insertMedicationEntryWithFreshId(
            course(id = 501L, medicationId = 2L).copy(remoteId = 77L, targetUid = "child", syncState = SyncState.PENDING)
        )
        val stale = medications.insertMedicationEntryWithFreshId(course(id = 502L, medicationId = 2L).copy(remoteId = 78L, targetUid = "child"))
        val courses = MutableStateFlow(mapOf("child" to OwnCollection(emptySet(), fromServer = true)))

        manager(personCourses = courses).start()
        runCurrent()

        assertEquals(listOf(stale.id), cancelled.map { it.id })
    }

    @Test
    fun `one person's course list syncs only that person again`() = runTest {
        roles.linkedChildren.value = listOf(LinkedChild("a", "A", "🦊", 0), LinkedChild("b", "B", "🐻", 1))
        roles.childrenMedicationRecords.value = mapOf("a" to listOf(record(2L, "Aerius")), "b" to listOf(record(3L, "Telfast")))
        roles.childrenMedicationEntries.value = mapOf("a" to listOf(course(id = 22L, medicationId = 2L)), "b" to listOf(course(id = 33L, medicationId = 3L)))
        val courses = MutableStateFlow<Map<String, OwnCollection>>(emptyMap())
        manager(personCourses = courses).start()
        runCurrent()
        val before = scheduledIds.groupingBy { it }.eachCount()

        courses.value = mapOf("a" to OwnCollection(setOf(22L), fromServer = true))
        runCurrent()

        val after = scheduledIds.groupingBy { it }.eachCount()
        assertEquals(before.getValue(22L) + 1, after.getValue(22L))
        assertEquals(before.getValue(33L), after.getValue(33L))
    }

    private fun childWithCourse() {
        roles.linkedChildren.value = listOf(LinkedChild("child", "Laps", "🦊", 0))
        roles.childrenMedicationRecords.value = mapOf("child" to listOf(record(2L, "Aerius")))
        roles.childrenMedicationEntries.value = mapOf("child" to listOf(course(id = 22L, medicationId = 2L)))
    }

    private fun alarms() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms

    private var realScheduler: MedicationReminderScheduler? = null

    private fun TestScope.scheduler(): MedicationReminderScheduler =
        realScheduler ?: MedicationReminderScheduler(
            app,
            medications,
            UserProfileStore(app.keyValueStore(UserProfileStore.PREFS_NAME)),
            DefaultClock(),
            backgroundScope
        ).also { realScheduler = it }

    private fun TestScope.manager(
        ownCollections: StateFlow<Map<String, OwnCollection>> = MutableStateFlow(emptyMap()),
        personCourses: StateFlow<Map<String, OwnCollection>> = MutableStateFlow(emptyMap()),
        lock: Mutex = Mutex(),
        deletedByAccountDeletion: (String, Long) -> Boolean = { _, _ -> false },
    ) = ReminderSyncManager(
        installState = AndroidReminderSyncInstallState(app, AndroidInstallReplanMarker(app)),
        syncAuth = roles,
        ownRemoteData = roles,
        linkedChildrenData = roles,
        dependentsData = roles,
        ownerNickname = roles::getOwnerNickname,
        medications = medications,
        scope = backgroundScope,
        ioDispatcher = StandardTestDispatcher(testScheduler),
        dayCheckInterval = 1.minutes,
        todayProvider = { DateUtils.today() },
        reminders = countingReplans(scheduler()),
        ownCollections = ownCollections,
        ownRoomLock = lock,
        personCourses = personCourses,
        deletedByAccountDeletion = deletedByAccountDeletion,
    )

    private fun countingReplans(scheduler: MedicationReminderScheduler): IMedicationReminderScheduler =
        object : IMedicationReminderScheduler by scheduler {
            override suspend fun replanAllReminders(): Boolean {
                replans++
                return replanSucceeds
            }

            override fun cancelReminder(entry: MedicationEntry) {
                cancelled += entry
                scheduler.cancelReminder(entry)
            }

            override fun scheduleReminder(entry: MedicationEntry, medicationName: String, personName: String?, isCustom: Boolean) {
                scheduledIds += entry.remoteId ?: entry.id
                scheduler.scheduleReminder(entry, medicationName, personName, isCustom)
            }
        }

    private fun record(id: Long, name: String) = MedicationRecord(id = id, name = name)

    private fun course(id: Long, medicationId: Long) = MedicationEntry(
        id = id,
        medicationId = medicationId,
        startDate = DateUtils.today(),
        reminderEnabled = true,
        reminderTime = "23:59",
    )
}
