package ee.nano.notification

import android.app.AlarmManager
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.DiaryDatabase
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.startReceiverKoin
import ee.nano.testsupport.stopReceiverKoin
import ee.nano.util.DateUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ReminderSyncManagerRolesTest {

    private lateinit var app: Application
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val roles = FakeSyncRoles()
    private val medications = FakeMedicationRepository()
    private val lock = Mutex()

    @Before
    fun setUp() {
        DiaryDatabase.resetInstanceForTests()
        app = ApplicationProvider.getApplicationContext()
        startReceiverKoin(app)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After
    fun tearDown() {
        scope.cancel()
        stopReceiverKoin()
        DiaryDatabase.resetInstanceForTests()
    }

    @Test
    fun `own, child and dependent courses are each adopted under their own subject`() {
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

        awaitAdopted(3)
        assertEquals(
            mapOf(11L to null, 22L to "child", 33L to "dep"),
            medications.entries.associate { it.remoteId to it.targetUid },
        )
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
        assertEquals(
            setOf("Ema", "Laps", "Vanaema"),
            alarms.map { shadowOf(it.operation).savedIntent.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_NAME) }.toSet(),
        )
    }

    @Test
    fun `a resync reads the roles' current values`() {
        val manager = manager()
        roles.currentUid.value = "parent"
        roles.remoteOwnMedicationRecords.value = listOf(record(1L, "Zyrtec"))
        roles.remoteOwnMedicationEntries.value = listOf(course(id = 11L, medicationId = 1L))

        manager.resyncAll()

        awaitAdopted(1)
        assertEquals(listOf(null), medications.entries.map { it.targetUid })
    }

    private fun manager() = ReminderSyncManager(
        context = app,
        syncAuth = roles,
        ownRemoteData = roles,
        linkedChildrenData = roles,
        dependentsData = roles,
        ownerNickname = roles::getOwnerNickname,
        medications = SerializedMedications(medications, lock),
        scope = scope,
        dayCheckIntervalMillis = 60_000L,
    )

    private fun awaitAdopted(count: Int) {
        val deadline = System.currentTimeMillis() + 10_000L
        while (adoptedCount() < count && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertEquals(count, adoptedCount())
    }

    private fun adoptedCount() = runBlocking { lock.withLock { medications.entries.size } }

    private class SerializedMedications(
        private val delegate: FakeMedicationRepository,
        private val lock: Mutex,
    ) : IMedicationRepository by delegate {
        override suspend fun adoptMedicationEntry(remote: MedicationEntry, record: MedicationRecord?, targetUid: String?) =
            lock.withLock { delegate.adoptMedicationEntry(remote, record, targetUid) }
        override suspend fun getActiveMedicationEntriesOwn() = lock.withLock { delegate.getActiveMedicationEntriesOwn() }
        override suspend fun getActiveMedicationEntriesTarget(targetUid: String) =
            lock.withLock { delegate.getActiveMedicationEntriesTarget(targetUid) }
        override suspend fun getMedicationEntryByRemoteIdAndTarget(remoteId: Long, targetUid: String?) =
            lock.withLock { delegate.getMedicationEntryByRemoteIdAndTarget(remoteId, targetUid) }
        override suspend fun getMedicationEntryByMatch(medicationId: Long, startDate: String, targetUid: String?) =
            lock.withLock { delegate.getMedicationEntryByMatch(medicationId, startDate, targetUid) }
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
