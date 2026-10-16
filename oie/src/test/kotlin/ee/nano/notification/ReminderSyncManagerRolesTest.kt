package ee.nano.notification

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import ee.nano.domain.model.SyncState
import ee.nano.domain.sync.OwnCollection
import ee.nano.domain.model.MedicationRecord
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.startReceiverKoin
import ee.nano.testsupport.stopReceiverKoin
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ReminderSyncManagerRolesTest {

    private lateinit var app: Application
    private val roles = FakeSyncRoles()
    private val medications = FakeMedicationRepository()
    private var replans = 0
    private var replanSucceeds = true

    @Before
    fun setUp() {
        DiaryDatabase.resetInstanceForTests()
        app = ApplicationProvider.getApplicationContext()
        startReceiverKoin(app)
        app.getSharedPreferences(ExactAlarmGrant.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        File(app.noBackupFilesDir, "reminders_planned_on_this_install").delete()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After
    fun tearDown() {
        stopReceiverKoin()
        DiaryDatabase.resetInstanceForTests()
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

    private fun TestScope.manager(ownCollections: StateFlow<Map<String, OwnCollection>> = MutableStateFlow(emptyMap())) = ReminderSyncManager(
        context = app,
        syncAuth = roles,
        ownRemoteData = roles,
        linkedChildrenData = roles,
        dependentsData = roles,
        ownerNickname = roles::getOwnerNickname,
        medications = medications,
        scope = backgroundScope,
        ioDispatcher = StandardTestDispatcher(testScheduler),
        dayCheckIntervalMillis = 60_000L,
        reminders = countingReplans(MedicationReminderScheduler(app, medications, UserProfileStore(app), DefaultClock(), backgroundScope)),
        ownCollections = ownCollections,
    )

    private fun countingReplans(scheduler: MedicationReminderScheduler): IMedicationReminderScheduler =
        object : IMedicationReminderScheduler by scheduler {
            override suspend fun replanAllReminders(): Boolean {
                replans++
                return replanSucceeds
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
