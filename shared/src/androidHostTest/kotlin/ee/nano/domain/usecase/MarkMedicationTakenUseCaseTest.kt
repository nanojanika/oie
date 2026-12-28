package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.StatusChange
import ee.nano.testsupport.remoteCleanupFlusher
import ee.nano.testsupport.statusChangesQueued
import ee.nano.testsupport.virtualTimeAppScope
import ee.nano.testsupport.remoteWriteRouter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkMedicationTakenUseCaseTest {

    private val record = MedicationRecord(id = 3L, name = "Tsetirisiin")
    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val profile = FakeUserProfileRepository()
    private val cleanups = FakePendingCleanupRepository()
    private val router = remoteWriteRouter(
        sync,
        profile,
        remoteDeletes = remoteCleanupFlusher(sync, profile, pendingCleanups = cleanups, scope = virtualTimeAppScope()).remoteDeletes
    )
    private val clock = TestClock("2026-06-15T08:00:00Z")

    private val uploaded: List<MedicationTakenLog>
        get() = sync.calls.filter { it.name == "uploadMedicationTakenLog" }.map { it.args[1] as MedicationTakenLog }
    private val uploadTargets: List<String>
        get() = sync.calls.filter { it.name == "uploadMedicationTakenLog" }.map { it.args[0] as String }
    private val order = mutableListOf<String>()
    private var completions = 0
    private val completed = mutableListOf<MedicationEntry>()
    private var uidReads = 0

    private fun mark(medications: FakeMedicationRepository, entryId: Long, targetUid: String? = null) = runBlocking {
        MarkMedicationTakenUseCase(medications, router, clock)(
            entryId,
            DAY,
            targetUid,
            takenByUid = {
                uidReads++
                "me"
            },
            onCourseCompleted = {
                completions++
                completed += it
                order += "completed after ${uploaded.size} upload(s)"
            },
        )
    }

    @Test
    fun `a local course is logged under its own id and uploaded as the shared fact`() {
        val course = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-05-01")
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(course))

        mark(medications, 9L)

        val stored = medications.takenLogs.single()
        assertEquals(9L to DAY, stored.medicationEntryId to stored.date)
        assertEquals("me", stored.takenByUid)
        val fact = uploaded.single()
        assertEquals(
            MedicationTakenLog(id = medicationTakenFactId(9L, DAY), medicationEntryId = 9L, date = DAY, takenAt = clock.nowMillis(), takenByUid = "me"),
            fact
        )
        assertEquals(0, completions)
        assertEquals(MedicationStatus.ACTIVE, medications.entries.single().status)
        assertTrue("a longer course's dose changes no status", cleanups.statusChangesQueued.isEmpty())
    }

    @Test
    fun `a dose on a day after today is refused - nothing is logged or uploaded`() {
        val planned = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-06-16", endDate = "2026-06-16")
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(planned))
        val useCase = MarkMedicationTakenUseCase(medications, router, clock)

        runBlocking { useCase(9L, "2026-06-16", null, takenByUid = { "me" }, onCourseCompleted = { completions++ }) }

        assertTrue(medications.takenLogs.isEmpty())
        assertTrue(uploaded.isEmpty())
        assertEquals(0, completions)
        assertEquals(MedicationStatus.ACTIVE, medications.entries.single().status)
        assertTrue(useCase.canMarkOn("2026-06-15"))
        assertTrue(!useCase.canMarkOn("2026-06-16"))
    }

    @Test
    fun `an adopted course's fact carries its remote id, its room log the local id`() {
        val adopted = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-05-01", remoteId = 900L, targetUid = "child")
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(adopted))

        mark(medications, 9L, targetUid = "child")

        assertEquals(9L, medications.takenLogs.single().medicationEntryId)
        assertEquals(medicationTakenFactId(900L, DAY) to 900L, uploaded.single().id to uploaded.single().medicationEntryId)
        assertEquals("the fact goes to the person the mark was made for", listOf("child"), uploadTargets)
    }

    @Test
    fun `a remote course's fact is the same shared fact a local mark would upload`() {
        val fact = MarkMedicationTakenUseCase.takenFact(900L, DAY, "parent")

        assertEquals(medicationTakenFactId(900L, DAY), fact.id)
        assertEquals(900L to DAY, fact.medicationEntryId to fact.date)
        assertEquals("parent", fact.takenByUid)
    }

    @Test
    fun `the only dose of a one-day course completes it`() {
        val oneDay = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, endDate = DAY, reminderEnabled = true)
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(oneDay))

        mark(medications, 9L)

        assertEquals(MedicationStatus.COMPLETED, medications.entries.single().status)
        assertEquals(1, completions)
        assertEquals("the completed course is handed over, so its reminder can be cancelled", oneDay, completed.single())
        assertEquals("the fact is uploaded before the course completes", listOf("completed after 1 upload(s)"), order)
        assertEquals(
            "the completion is queued for the remote copy, status only",
            listOf(StatusChange(null, 9L, MedicationStatus.COMPLETED, 0L)),
            cleanups.statusChangesQueued
        )
    }

    @Test
    fun `an adopted one-day course of a child queues its completion under its remote id for the child`() {
        val oneDay = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, endDate = DAY, remoteId = 900L, targetUid = "child", updatedAt = 7L)
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(oneDay))

        mark(medications, 9L, targetUid = "child")

        assertEquals(listOf(StatusChange("child", 900L, MedicationStatus.COMPLETED, 7L)), cleanups.statusChangesQueued)
    }

    @Test
    fun `a course id with no stored course marks nothing, uploads nothing and completes nothing`() {
        val medications =
            FakeMedicationRepository(records = listOf(record), entries = listOf(MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, endDate = DAY)))
        val missing = object : IMedicationRepository by medications {
            override suspend fun getMedicationEntry(id: Long): MedicationEntry? = null
        }

        runBlocking {
            MarkMedicationTakenUseCase(missing, router, clock)(9L, DAY, null, { "me" }, onCourseCompleted = { completions++ })
        }

        assertTrue(uploaded.isEmpty())
        assertTrue(medications.takenLogs.isEmpty())
        assertEquals(0, completions)
        assertEquals(MedicationStatus.ACTIVE, medications.entries.single().status)
    }

    @Test
    fun `a repeated mark on the same date changes nothing`() {
        val course = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, endDate = DAY)
        val medications = FakeMedicationRepository(records = listOf(record), entries = listOf(course))
        mark(medications, 9L)
        sync.calls.clear()
        completions = 0
        uidReads = 0

        mark(medications, 9L)

        assertEquals(1, medications.takenLogs.size)
        assertTrue(uploaded.isEmpty())
        assertEquals(0, completions)
        assertEquals("the profile is not read for a day already marked", 0, uidReads)
    }

    private companion object {
        const val DAY = "2026-05-04"
    }
}
