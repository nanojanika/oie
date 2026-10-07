package ee.nano.sync

import ee.nano.testsupport.AppLogRule
import com.google.firebase.firestore.FieldValue
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.SentRecord
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.testsupport.FakeFirestore
import ee.nano.testsupport.FakeFirestore.Op
import ee.nano.testsupport.FakeFirestore.Write
import ee.nano.testsupport.stubAndroidLog
import ee.nano.testsupport.unstubAndroidLog
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MedicationSyncManagerTest {

    @get:org.junit.Rule
    val appLog = AppLogRule()

    private val fake = FakeFirestore()
    private val db = fake.db
    private val serverTimestamp = mockk<FieldValue>()
    private var rejections = 0
    private lateinit var manager: MedicationSyncManager

    private fun runManagerTest(body: suspend TestScope.() -> Unit) = runTest {
        manager = MedicationSyncManager(this) { rejections++ }
        body()
    }

    @Before
    fun setup() {
        stubAndroidLog()
        mockkStatic(FieldValue::class)
        every { FieldValue.serverTimestamp() } returns serverTimestamp
    }

    @After
    fun tearDown() {
        unmockkStatic(FieldValue::class)
        unstubAndroidLog()
    }

    @Test
    fun `medication record is set under the owner's marks with a server createdAt`() = runManagerTest {
        manager.uploadMedicationRecord(db, ME, ME, record, isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.SET, "marks/$ME/medicationRecords/41", recordPayload())), fake.writes)
    }

    @Test
    fun `medication record delete removes the owner's document`() = runManagerTest {
        manager.deleteMedicationRecordRemote(db, ME, ME, 41L, isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.DELETE, "marks/$ME/medicationRecords/41")), fake.writes)
    }

    @Test
    fun `a dependent's medication record is set and deleted under the parent's dependents`() = runManagerTest {
        manager.uploadMedicationRecord(db, ME, DEP, record, isDependent = true)
        manager.deleteMedicationRecordRemote(db, ME, DEP, 42L, isDependent = true)
        advanceUntilIdle()

        assertEquals(
            listOf(
                Write(Op.SET, "marks/$ME/dependents/$DEP/medicationRecords/41", recordPayload()),
                Write(Op.DELETE, "marks/$ME/dependents/$DEP/medicationRecords/42")
            ),
            fake.writes
        )
    }

    @Test
    fun `linked child medication entry is set under the child's marks`() = runManagerTest {
        manager.uploadMedicationEntry(db, ME, CHILD, entry, record = null, isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.SET, "marks/$CHILD/medicationEntries/51", entryPayload())), fake.writes)
    }

    @Test
    fun `an adopted entry is uploaded under its remote id, not its Room id`() = runManagerTest {
        manager.uploadMedicationEntry(db, ME, CHILD, entry.copy(id = 7, remoteId = 51), record = null, isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.SET, "marks/$CHILD/medicationEntries/51", entryPayload())), fake.writes)
    }

    @Test
    fun `dependent medication entry also uploads its missing record next to it`() = runManagerTest {
        manager.uploadMedicationEntry(db, ME, DEP, entry, record, isDependent = true)
        advanceUntilIdle()

        assertEquals(
            listOf(
                Write(Op.SET, "marks/$ME/dependents/$DEP/medicationEntries/51", entryPayload()),
                Write(Op.SET, "marks/$ME/dependents/$DEP/medicationRecords/41", recordPayload())
            ),
            fake.writes
        )
    }

    @Test
    fun `an existing remote record is not rewritten with the entry`() = runManagerTest {
        fake.seed("marks/$ME/medicationRecords/41", mapOf("name" to "Zyrtec"))

        manager.uploadMedicationEntry(db, ME, ME, entry, record, isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.SET, "marks/$ME/medicationEntries/51", entryPayload())), fake.writes)
        assertEquals(mapOf("name" to "Zyrtec"), fake.data("marks/$ME/medicationRecords/41"))
    }

    @Test
    fun `a rejected record auto-upload is reported once and keeps the entry`() = runManagerTest {
        fake.fail("marks/$CHILD/medicationRecords/41", FakeFirestore.permissionDenied(), on = FakeFirestore.On.WRITE)

        manager.uploadMedicationEntry(db, ME, CHILD, entry, record, isDependent = false)
        advanceUntilIdle()

        assertEquals(1, rejections)
        assertEquals(listOf(Write(Op.SET, "marks/$CHILD/medicationEntries/51", entryPayload())), fake.writes)
        assertEquals(1, appLog.count("MedicationSyncManager", "Auto-upload medication record failed: PERMISSION_DENIED"))
    }

    @Test
    fun `a rejected entry upload is reported once and skips the record`() = runManagerTest {
        fake.fail("marks/$CHILD/medicationEntries/51", FakeFirestore.permissionDenied())

        manager.uploadMedicationEntry(db, ME, CHILD, entry, record, isDependent = false)
        advanceUntilIdle()

        assertEquals(1, rejections)
        assertTrue(fake.writes.isEmpty())
        assertEquals(1, appLog.count("MedicationSyncManager", "MedicationEntry upload failed: PERMISSION_DENIED"))
    }

    @Test
    fun `every medication write and delete rejected by the rules is reported once`() = runManagerTest {
        val cases: List<Pair<String, (MedicationSyncManager) -> Unit>> = listOf(
            "marks/$CHILD/medicationRecords/41" to { m -> m.uploadMedicationRecord(db, ME, CHILD, record, isDependent = false) },
            "marks/$CHILD/medicationRecords/42" to { m -> m.deleteMedicationRecordRemote(db, ME, CHILD, 42L, isDependent = false) },
            "marks/$ME/dependents/$DEP/medicationRecords/43" to { m -> m.uploadMedicationRecord(db, ME, DEP, record.copy(id = 43L), isDependent = true) },
            "marks/$ME/dependents/$DEP/medicationRecords/44" to { m -> m.deleteMedicationRecordRemote(db, ME, DEP, 44L, isDependent = true) },
            "marks/$CHILD/medicationEntries/51" to { m -> m.uploadMedicationEntry(db, ME, CHILD, entry, null, isDependent = false) },
            "marks/$ME/dependents/$DEP/medicationEntries/51" to { m -> m.uploadMedicationEntry(db, ME, DEP, entry, null, isDependent = true) },
            "marks/$CHILD/medicationEntries/52" to { m -> m.deleteMedicationEntryRemote(db, ME, CHILD, 52L, isDependent = false) },
            "marks/$ME/dependents/$DEP/medicationEntries/53" to { m -> m.deleteMedicationEntryRemote(db, ME, DEP, 53L, isDependent = true) },
            "marks/$CHILD/medicationTakenLogs/61" to { m -> m.deleteMedicationTakenLogRemote(db, ME, CHILD, 61L, isDependent = false) },
            "marks/$ME/dependents/$DEP/medicationTakenLogs/62" to { m -> m.deleteMedicationTakenLogRemote(db, ME, DEP, 62L, isDependent = true) }
        )
        cases.forEach { (path, write) ->
            val before = rejections
            fake.fail(path, FakeFirestore.permissionDenied())

            write(manager)
            advanceUntilIdle()

            assertEquals(path, before + 1, rejections)
        }
        assertTrue(fake.writes.isEmpty())
    }

    @Test
    fun `medication entry deletes use the own and the dependent path`() = runManagerTest {
        manager.deleteMedicationEntryRemote(db, ME, ME, 51L, isDependent = false)
        manager.deleteMedicationEntryRemote(db, ME, DEP, 52L, isDependent = true)
        advanceUntilIdle()

        assertEquals(
            listOf(
                Write(Op.DELETE, "marks/$ME/medicationEntries/51"),
                Write(Op.DELETE, "marks/$ME/dependents/$DEP/medicationEntries/52")
            ),
            fake.writes
        )
    }

    @Test
    fun `the outbox's record and course writes carry their edit stamp and complete before returning`() = runManagerTest {
        manager.uploadMedicationRecordAwait(db, ME, DEP, record.copy(createdAt = RECORDED, updatedAt = 7_001L), isDependent = true)
        manager.uploadMedicationEntryAwait(db, ME, CHILD, entry.copy(createdAt = RECORDED, updatedAt = 7_002L), record = null, isDependent = false)

        assertEquals(
            listOf(
                Write(Op.SET, "marks/$ME/dependents/$DEP/medicationRecords/41", recordPayload() + ("createdAt" to RECORDED_TIMESTAMP) + ("updatedAt" to 7_001L)),
                Write(Op.SET, "marks/$CHILD/medicationEntries/51", entryPayload() + ("createdAt" to RECORDED_TIMESTAMP) + ("updatedAt" to 7_002L))
            ),
            fake.writes
        )
    }

    @Test
    fun `the outbox's course write throws on failure and reports nothing, while its record stays best effort`() = runManagerTest {
        val denied = FakeFirestore.permissionDenied()
        fake.fail("marks/$ME/medicationEntries/51", denied)
        assertSame(denied, runCatching { manager.uploadMedicationEntryAwait(db, ME, ME, entry, record, isDependent = false) }.exceptionOrNull())
        assertEquals(0, rejections)

        fake.fail("marks/$ME/medicationRecords/41", RuntimeException("offline"))
        manager.uploadMedicationEntryAwait(db, ME, ME, entry.copy(id = 52L, createdAt = RECORDED), record, isDependent = false)
        assertEquals(listOf(Write(Op.SET, "marks/$ME/medicationEntries/52", entryPayload() + ("createdAt" to RECORDED_TIMESTAMP))), fake.writes)
    }

    @Test
    fun `the outbox's record write throws on failure`() = runManagerTest {
        fake.fail("marks/$ME/medicationRecords/41")

        assertTrue(runCatching { manager.uploadMedicationRecordAwait(db, ME, ME, record, isDependent = false) }.isFailure)
        assertEquals(emptyList<Write>(), fake.writes)
        assertEquals(0, rejections)
    }

    @Test
    fun `a taken log stamped with an edit time carries it`() = runManagerTest {
        manager.uploadMedicationTakenLogAwait(db, ME, ME, takenLog.copy(updatedAt = 7_003L)) { _, _ -> false }

        assertEquals(listOf(Write(Op.SET, "marks/$ME/medicationTakenLogs/$FACT_ID", takenLogPayload() + ("updatedAt" to 7_003L))), fake.writes)
    }

    @Test
    fun `an accepted record or course upload is reported as sent, a failed one is not`() = runTest {
        val sent = mutableListOf<SentRecord>()
        val reporting = MedicationSyncManager(this, { sent += it }) { rejections++ }
        fake.fail("marks/$ME/medicationRecords/41")

        reporting.uploadMedicationRecord(db, ME, ME, record, isDependent = false)
        reporting.uploadMedicationEntry(db, ME, CHILD, entry, record = null, isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf<SentRecord>(SentRecord.Course(entry)), sent)
    }

    @Test
    fun `awaited taken log is set under the fact id in the resolved own namespace`() = runManagerTest {
        val asked = mutableListOf<Pair<String, String>>()

        manager.uploadMedicationTakenLogAwait(db, ME, CHILD, takenLog) { uid, current -> asked += uid to current; false }

        assertEquals(listOf(CHILD to ME), asked)
        assertEquals(listOf(Write(Op.SET, "marks/$CHILD/medicationTakenLogs/$FACT_ID", takenLogPayload())), fake.writes)
    }

    @Test
    fun `awaited taken log for a dependent is set under the parent's dependents`() = runManagerTest {
        manager.uploadMedicationTakenLogAwait(db, ME, DEP, takenLog) { _, _ -> true }

        assertEquals(listOf(Write(Op.SET, "marks/$ME/dependents/$DEP/medicationTakenLogs/$FACT_ID", takenLogPayload())), fake.writes)
    }

    @Test
    fun `awaited taken log failure reaches the caller instead of the rejection callback`() = runManagerTest {
        val denied = FakeFirestore.permissionDenied()
        fake.fail("marks/$CHILD/medicationTakenLogs/$FACT_ID", denied)

        val thrown = runCatching { manager.uploadMedicationTakenLogAwait(db, ME, CHILD, takenLog) { _, _ -> false } }

        assertSame(denied, thrown.exceptionOrNull())
        assertEquals(0, rejections)
    }

    @Test
    fun `taken log deletes use the own and the dependent path`() = runManagerTest {
        manager.deleteMedicationTakenLogRemote(db, ME, CHILD, 61L, isDependent = false)
        manager.deleteMedicationTakenLogRemote(db, ME, DEP, 62L, isDependent = true)
        advanceUntilIdle()

        assertEquals(
            listOf(
                Write(Op.DELETE, "marks/$CHILD/medicationTakenLogs/61"),
                Write(Op.DELETE, "marks/$ME/dependents/$DEP/medicationTakenLogs/62")
            ),
            fake.writes
        )
    }

    @Test
    fun `taken log delete failing with a plain exception is only logged`() = runManagerTest {
        fake.fail("marks/$CHILD/medicationTakenLogs/61")

        manager.deleteMedicationTakenLogRemote(db, ME, CHILD, 61L, isDependent = false)
        advanceUntilIdle()

        assertEquals(0, rejections)
        assertEquals(1, appLog.count("MedicationSyncManager", "MedicationTakenLog delete failed: offline"))
    }

    @Test
    fun `clear empties every flow`() = runManagerTest {
        populate()

        manager.clear()

        assertTrue(manager.childrenMedicationEntries.value.isEmpty())
        assertTrue(manager.childrenMedicationRecords.value.isEmpty())
        assertTrue(manager.childrenMedicationTakenLogs.value.isEmpty())
        assertOwnEmpty()
        assertTrue(manager.dependentMedicationEntries.value.isEmpty())
        assertTrue(manager.dependentMedicationRecords.value.isEmpty())
        assertTrue(manager.dependentMedicationTakenLogs.value.isEmpty())
    }

    @Test
    fun `clearOwn empties only the own flows`() = runManagerTest {
        populate()

        manager.clearOwn()

        assertOwnEmpty()
        assertEquals(setOf(CHILD, OTHER_CHILD), manager.childrenMedicationEntries.value.keys)
        assertEquals(setOf(DEP), manager.dependentMedicationEntries.value.keys)
    }

    @Test
    fun `onChildRemoved keys out only that child`() = runManagerTest {
        populate()

        manager.onChildRemoved(CHILD)

        assertEquals(setOf(OTHER_CHILD), manager.childrenMedicationEntries.value.keys)
        assertEquals(setOf(OTHER_CHILD), manager.childrenMedicationRecords.value.keys)
        assertEquals(setOf(OTHER_CHILD), manager.childrenMedicationTakenLogs.value.keys)
        assertEquals(listOf(entry), manager.remoteOwnMedicationEntries.value)
        assertEquals(setOf(DEP), manager.dependentMedicationEntries.value.keys)
    }

    @Test
    fun `onDependentRemoved keys out only that dependent`() = runManagerTest {
        populate()

        manager.onDependentRemoved(DEP)

        assertTrue(manager.dependentMedicationEntries.value.isEmpty())
        assertTrue(manager.dependentMedicationRecords.value.isEmpty())
        assertTrue(manager.dependentMedicationTakenLogs.value.isEmpty())
        assertEquals(setOf(CHILD, OTHER_CHILD), manager.childrenMedicationRecords.value.keys)
    }

    private fun recordPayload() = mapOf<String, Any?>(
        "name" to "Zyrtec", "dosage" to "10 mg", "category" to "NASAL_SPRAY", "icon" to "👃",
        "isCustom" to true, "targetUid" to CHILD, "createdAt" to serverTimestamp
    )

    private fun entryPayload() = mapOf<String, Any?>(
        "medicationId" to 41L,
        "startDate" to "2026-05-01",
        "endDate" to "2026-05-31",
        "status" to "ACTIVE",
        "notes" to "after breakfast",
        "createdAt" to serverTimestamp,
        "reminderEnabled" to true,
        "reminderIntervalDays" to 2,
        "reminderTime" to "08:30",
        "targetUid" to CHILD,
        "reminderType" to "WEEKDAYS",
        "reminderWeekdays" to "1,3"
    )

    private fun takenLogPayload() = mapOf<String, Any?>(
        "medicationEntryId" to 51L, "date" to "2026-05-04", "takenAt" to serverTimestamp, "takenByUid" to ME
    )

    private fun populate() {
        listOf(CHILD, OTHER_CHILD).forEach { child ->
            manager.setChildrenMedicationEntries(child, listOf(entry))
            manager.setChildrenMedicationRecords(child, listOf(record))
            manager.setChildrenMedicationTakenLogs(child, listOf(takenLog))
        }
        manager.setOwnMedicationEntries(listOf(entry))
        manager.setOwnMedicationRecords(listOf(record))
        manager.setOwnMedicationTakenLogs(listOf(takenLog))
        manager.setDependentMedicationEntries(DEP, listOf(entry))
        manager.setDependentMedicationRecords(DEP, listOf(record))
        manager.setDependentMedicationTakenLogs(DEP, listOf(takenLog))
    }

    private fun assertOwnEmpty() {
        assertTrue(manager.remoteOwnMedicationEntries.value.isEmpty())
        assertTrue(manager.remoteOwnMedicationRecords.value.isEmpty())
        assertTrue(manager.remoteOwnMedicationTakenLogs.value.isEmpty())
    }

    private companion object {
        const val ME = "me"
        const val CHILD = "kid"
        const val OTHER_CHILD = "kid2"
        const val DEP = "dep1"

        val record = MedicationRecord(
            id = 41L, name = "Zyrtec", dosage = "10 mg", category = MedicationCategory.NASAL_SPRAY,
            icon = "👃", isCustom = true, targetUid = CHILD
        )
        val entry = MedicationEntry(
            id = 51L, medicationId = 41L, startDate = "2026-05-01", endDate = "2026-05-31",
            status = MedicationStatus.ACTIVE, notes = "after breakfast", reminderEnabled = true,
            reminderIntervalDays = 2, reminderTime = "08:30", targetUid = CHILD,
            reminderType = ReminderType.WEEKDAYS, reminderWeekdays = "1,3"
        )
        val takenLog = MedicationTakenLog(id = 61L, medicationEntryId = 51L, date = "2026-05-04", takenByUid = ME)
        val FACT_ID = medicationTakenFactId(51L, "2026-05-04")
        const val RECORDED = 1_758_000_000_123L
        val RECORDED_TIMESTAMP = com.google.firebase.Timestamp(1_758_000_000L, 123_000_000)
    }
}
