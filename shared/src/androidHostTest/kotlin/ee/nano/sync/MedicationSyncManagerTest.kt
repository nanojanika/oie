package ee.nano.sync

import ee.nano.testsupport.AppLogRule
import ee.nano.util.DefaultClock
import com.google.firebase.Timestamp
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MedicationSyncManagerTest {

    @get:Rule
    val appLog = AppLogRule()

    private val fake = FakeFirestore()
    private val db = fake.db
    private val serverTimestamp = mockk<FieldValue>()
    private var rejections = 0
    private lateinit var manager: MedicationSyncManager

    private fun runManagerTest(body: suspend TestScope.() -> Unit) = runTest {
        manager = MedicationSyncManager(this, DefaultClock()) { rejections++ }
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
    fun `medication record is set under the owner's marks with its own createdAt`() = runManagerTest {
        manager.uploadMedicationRecord(db, ME, ME, record, isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.SET, "marks/$ME/medicationRecords/41", recordPayload())), fake.writes)
    }

    @Test
    fun `medication record delete removes the owner's document`() = runManagerTest {
        manager.deleteMedicationRecordRemoteAwait(db, ME, ME, 41L, isDependent = false)

        assertEquals(listOf(Write(Op.DELETE, "marks/$ME/medicationRecords/41")), fake.writes)
    }

    @Test
    fun `a dependent's medication record is set and deleted under the parent's dependents`() = runManagerTest {
        manager.uploadMedicationRecord(db, ME, DEP, record, isDependent = true)
        advanceUntilIdle()
        manager.deleteMedicationRecordRemoteAwait(db, ME, DEP, 42L, isDependent = true)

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
    fun `an edited course keeps the createdAt it was recorded with`() = runManagerTest {
        manager.uploadMedicationEntry(db, ME, CHILD, entry, record = null, isDependent = false)
        manager.uploadMedicationEntry(db, ME, CHILD, entry.copy(notes = "before bed"), record = null, isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf(RECORDED_TIMESTAMP, RECORDED_TIMESTAMP), fake.writes.map { it.data!!["createdAt"] })
    }

    @Test
    fun `an adopted entry is uploaded under its remote id, not its Room id`() = runManagerTest {
        manager.uploadMedicationEntry(db, ME, CHILD, entry.copy(id = 7, remoteId = 51), record = null, isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf(Write(Op.SET, "marks/$CHILD/medicationEntries/51", entryPayload())), fake.writes)
    }

    @Test
    fun `an automatic status change updates the status and its statusBase marker alone, the owner's and a dependent's`() = runManagerTest {
        fake.seed("marks/$ME/medicationEntries/51", mapOf("startDate" to "2026-05-01", "status" to "ACTIVE", "updatedAt" to 5L))
        fake.seed("marks/$ME/dependents/$DEP/medicationEntries/52", mapOf("status" to "PLANNED", "updatedAt" to 6L))

        manager.updateCourseStatusAwait(db.marksRoot(ME, ME, isDependent = false), 51L, MedicationStatus.COMPLETED, derivedFrom = 5L)
        manager.updateCourseStatusAwait(db.marksRoot(ME, DEP, isDependent = true), 52L, MedicationStatus.ACTIVE, derivedFrom = 6L)

        assertEquals(
            listOf(
                Write(Op.UPDATE, "marks/$ME/medicationEntries/51", mapOf("status" to "COMPLETED", "statusBase" to 5L)),
                Write(Op.UPDATE, "marks/$ME/dependents/$DEP/medicationEntries/52", mapOf("status" to "ACTIVE", "statusBase" to 6L))
            ),
            fake.writes
        )
        assertEquals(
            "every other field, the stamp too, is left as it was; the marker is added",
            mapOf("startDate" to "2026-05-01", "status" to "COMPLETED", "updatedAt" to 5L, "statusBase" to 5L),
            fake.data("marks/$ME/medicationEntries/51")
        )
    }

    @Test
    fun `an automatic status change of a course gone from the server fails and recreates nothing`() = runManagerTest {
        val failure = runCatching {
            manager.updateCourseStatusAwait(db.marksRoot(ME, ME, isDependent = false), 51L, MedicationStatus.COMPLETED, derivedFrom = 5L)
        }.exceptionOrNull()

        assertTrue(failure?.isNotFound() == true)
        assertEquals(emptyList<Write>(), fake.writes)
        assertEquals(null, fake.data("marks/$ME/medicationEntries/51"))
        assertEquals("no rejection card", 0, rejections)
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
    fun `every medication upload rejected by the rules is reported once`() = runManagerTest {
        val cases: List<Pair<String, (MedicationSyncManager) -> Unit>> = listOf(
            "marks/$CHILD/medicationRecords/41" to { m -> m.uploadMedicationRecord(db, ME, CHILD, record, isDependent = false) },
            "marks/$ME/dependents/$DEP/medicationRecords/43" to { m -> m.uploadMedicationRecord(db, ME, DEP, record.copy(id = 43L), isDependent = true) },
            "marks/$CHILD/medicationEntries/51" to { m -> m.uploadMedicationEntry(db, ME, CHILD, entry, null, isDependent = false) },
            "marks/$ME/dependents/$DEP/medicationEntries/51" to { m -> m.uploadMedicationEntry(db, ME, DEP, entry, null, isDependent = true) },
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
        manager.deleteMedicationEntryRemoteAwait(db, ME, ME, 51L, isDependent = false)
        manager.deleteMedicationEntryRemoteAwait(db, ME, DEP, 52L, isDependent = true)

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
        manager.uploadMedicationRecordAwait(db, ME, DEP, record.copy(updatedAt = 7_001L), isDependent = true)
        manager.uploadMedicationEntryAwait(db, ME, CHILD, entry.copy(updatedAt = 7_002L), record = null, isDependent = false)

        assertEquals(
            listOf(
                Write(Op.SET, "marks/$ME/dependents/$DEP/medicationRecords/41", recordPayload() + ("updatedAt" to 7_001L)),
                Write(Op.SET, "marks/$CHILD/medicationEntries/51", entryPayload() + ("updatedAt" to 7_002L))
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
        manager.uploadMedicationEntryAwait(db, ME, ME, entry.copy(id = 52L), record, isDependent = false)
        assertEquals(listOf(Write(Op.SET, "marks/$ME/medicationEntries/52", entryPayload())), fake.writes)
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
        manager.uploadMedicationTakenLogAwait(db, ME, ME, takenLog.copy(updatedAt = 7_003L), isDependent = false)

        assertEquals(listOf(Write(Op.SET, "marks/$ME/medicationTakenLogs/$FACT_ID", takenLogPayload() + ("updatedAt" to 7_003L))), fake.writes)
    }

    @Test
    fun `an accepted record or course upload is reported as sent, a failed one is not`() = runTest {
        val sent = mutableListOf<SentRecord>()
        val reporting = MedicationSyncManager(this, DefaultClock(), { sent += it }) { rejections++ }
        fake.fail("marks/$ME/medicationRecords/41")

        reporting.uploadMedicationRecord(db, ME, ME, record, isDependent = false)
        reporting.uploadMedicationEntry(db, ME, CHILD, entry, record = null, isDependent = false)
        advanceUntilIdle()

        assertEquals(listOf<SentRecord>(SentRecord.Course(entry)), sent)
    }

    @Test
    fun `awaited taken log is set under the fact id in the person's own namespace`() = runManagerTest {
        manager.uploadMedicationTakenLogAwait(db, ME, CHILD, takenLog, isDependent = false)

        assertEquals(listOf(Write(Op.SET, "marks/$CHILD/medicationTakenLogs/$FACT_ID", takenLogPayload())), fake.writes)
    }

    @Test
    fun `awaited taken log for a dependent is set under the parent's dependents`() = runManagerTest {
        manager.uploadMedicationTakenLogAwait(db, ME, DEP, takenLog, isDependent = true)

        assertEquals(listOf(Write(Op.SET, "marks/$ME/dependents/$DEP/medicationTakenLogs/$FACT_ID", takenLogPayload())), fake.writes)
    }

    @Test
    fun `awaited taken log failure reaches the caller instead of the rejection callback`() = runManagerTest {
        val denied = FakeFirestore.permissionDenied()
        fake.fail("marks/$CHILD/medicationTakenLogs/$FACT_ID", denied)

        val thrown = runCatching { manager.uploadMedicationTakenLogAwait(db, ME, CHILD, takenLog, isDependent = false) }

        assertSame(denied, thrown.exceptionOrNull())
        assertEquals(0, rejections)
    }

    @Test
    fun `taken log deletes use the own and the dependent path`() = runManagerTest {
        manager.deleteMedicationTakenLogRemoteAwait(db, ME, CHILD, 61L, isDependent = false)
        manager.deleteMedicationTakenLogRemoteAwait(db, ME, DEP, 62L, isDependent = true)

        assertEquals(
            listOf(
                Write(Op.DELETE, "marks/$CHILD/medicationTakenLogs/61"),
                Write(Op.DELETE, "marks/$ME/dependents/$DEP/medicationTakenLogs/62")
            ),
            fake.writes
        )
    }

    @Test
    fun `an awaited delete throws its failure to the tombstone queue and reports nothing itself`() = runManagerTest {
        val denied = FakeFirestore.permissionDenied()
        fake.fail("marks/$CHILD/medicationTakenLogs/61", denied)

        val thrown = runCatching { manager.deleteMedicationTakenLogRemoteAwait(db, ME, CHILD, 61L, isDependent = false) }

        assertSame(denied, thrown.exceptionOrNull())
        assertEquals(0, rejections)
        assertTrue(fake.writes.isEmpty())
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
        "isCustom" to true, "targetUid" to CHILD, "createdAt" to RECORDED_TIMESTAMP
    )

    private fun entryPayload() = mapOf<String, Any?>(
        "medicationId" to 41L,
        "startDate" to "2026-05-01",
        "endDate" to "2026-05-31",
        "status" to "COMPLETED",
        "notes" to "after breakfast",
        "createdAt" to RECORDED_TIMESTAMP,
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
            id = 41L,
            name = "Zyrtec",
            dosage = "10 mg",
            category = MedicationCategory.NASAL_SPRAY,
            icon = "👃",
            isCustom = true,
            targetUid = CHILD,
            createdAt = RECORDED
        )
        val entry = MedicationEntry(
            id = 51L,
            medicationId = 41L,
            startDate = "2026-05-01",
            endDate = "2026-05-31",
            status = MedicationStatus.ACTIVE,
            notes = "after breakfast",
            reminderEnabled = true,
            reminderIntervalDays = 2,
            reminderTime = "08:30",
            targetUid = CHILD,
            reminderType = ReminderType.WEEKDAYS,
            reminderWeekdays = "1,3",
            createdAt = RECORDED
        )
        val takenLog = MedicationTakenLog(id = 61L, medicationEntryId = 51L, date = "2026-05-04", takenByUid = ME)
        val FACT_ID = medicationTakenFactId(51L, "2026-05-04")
        const val RECORDED = 1_758_000_000_123L
        val RECORDED_TIMESTAMP = Timestamp(1_758_000_000L, 123_000_000)
    }
}
