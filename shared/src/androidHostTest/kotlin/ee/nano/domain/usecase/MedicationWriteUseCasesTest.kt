package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.MedicationCourseProblem
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakeMedicationReminderScheduler.Call
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.medicationEntriesDeleted
import ee.nano.testsupport.medicationEntriesUploaded
import ee.nano.testsupport.medicationRecordsDeleted
import ee.nano.testsupport.medicationRecordsUploaded
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.remoteWriteRouter
import ee.nano.testsupport.takenLogsDeleted
import ee.nano.testsupport.targetsOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MedicationWriteUseCasesTest {

    private val cetirizine = MedicationRecord(id = 3L, name = "Tsetirisiin")
    private val reminders = FakeMedicationReminderScheduler()
    private val sync = FakeSyncRoles().apply {
        currentUid.value = "me"
        dependents.value = listOf(DependentPerson(id = DEP, nickname = "Vanaisa", avatar = "👴", colorIndex = 0))
    }
    private val router = remoteWriteRouter(sync, FakeUserProfileRepository())
    private val clock = TestClock("2026-06-15T08:00:00Z")

    private fun failingWrites(medications: FakeMedicationRepository) = object : IMedicationRepository by medications {
        override suspend fun updateMedicationEntry(entry: MedicationEntry) = throw IllegalStateException("abort")
        override suspend fun deleteMedicationEntry(entry: MedicationEntry) = throw IllegalStateException("abort")
        override suspend fun deleteMedication(medication: MedicationRecord) = throw IllegalStateException("abort")
        override suspend fun deleteMedicationTakenLogsForEntryInRange(entryId: Long, startDate: String, endDate: String, targetUid: String?) =
            throw IllegalStateException("abort")
    }

    private fun assertAborts(block: suspend () -> Unit) = runBlocking {
        try {
            block()
            fail("the write's abort must reach the caller")
        } catch (e: IllegalStateException) {
            assertEquals("abort", e.message)
        }
    }

    @Test
    fun `an edited course keeps its remote id, moves its alarm and is uploaded with its record`() {
        val stored = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, reminderEnabled = true, remoteId = 900L, reminderTime = "08:00")
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(stored))
        var personNameReads = 0

        val problems = runBlocking {
            UpdateMedicationEntryUseCase(medications, reminders, router)(
                stored.copy(remoteId = null, reminderTime = "20:00"),
                targetUid = null,
                personName = {
                    personNameReads++
                    "Mari"
                },
            )
        }

        val saved = medications.entries.single()
        assertEquals(emptySet<MedicationCourseProblem>(), problems)
        assertEquals(900L, saved.remoteId)
        assertEquals("20:00", saved.reminderTime)
        assertEquals(listOf(Call.CancelEntry(stored), Call.Schedule(saved, "Tsetirisiin", "Mari", false)), reminders.calls)
        assertEquals(1, personNameReads)
        assertEquals(listOf(saved), sync.medicationEntriesUploaded)
        assertEquals(listOf("me"), sync.targetsOf("uploadMedicationEntry"))
    }

    @Test
    fun `an edited course keeps the stored creation time even when the edit carries a newer one`() {
        val stored = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, createdAt = 1_000L)
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(stored))

        runBlocking { UpdateMedicationEntryUseCase(medications, reminders, router)(stored.copy(notes = "2 tabletti", createdAt = 9_000L), null) { "Mari" } }

        assertEquals(1_000L, medications.entries.single().createdAt)
        assertEquals(listOf(1_000L), sync.medicationEntriesUploaded.map { it.createdAt })
    }

    @Test
    fun `a course edited with reminders off only loses its alarm`() {
        val stored = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, reminderEnabled = true)
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(stored))

        runBlocking {
            UpdateMedicationEntryUseCase(medications, reminders, router)(stored.copy(reminderEnabled = false), null) {
                fail()
                ""
            }
        }

        assertEquals(listOf(Call.CancelEntry(stored)), reminders.calls)
        assertEquals(listOf(stored.copy(reminderEnabled = false)), sync.medicationEntriesUploaded)
    }

    @Test
    fun `a course breaking the course rule is refused before anything is written`() {
        val stored = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY)
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(stored))
        val broken = stored.copy(endDate = "2026-05-01", reminderEnabled = true, reminderType = ReminderType.DAYS, reminderIntervalDays = 0)

        val problems = runBlocking { UpdateMedicationEntryUseCase(medications, reminders, router)(broken, null) { "Mari" } }

        assertEquals(setOf(MedicationCourseProblem.END_BEFORE_START, MedicationCourseProblem.INTERVAL), problems)
        assertEquals(listOf(stored), medications.entries)
        assertTrue(reminders.calls.isEmpty())
        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `an edit whose write aborts moves no alarm and uploads nothing`() {
        val stored = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, reminderEnabled = true)
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(stored))

        assertAborts { UpdateMedicationEntryUseCase(failingWrites(medications), reminders, router)(stored.copy(notes = "new"), null) { "Mari" } }

        assertTrue(reminders.calls.isEmpty())
        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `a deleted course loses its logs, its alarm and its remote copy under the canonical id`() {
        val course = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, remoteId = 900L, targetUid = DEP)
        val medications = FakeMedicationRepository(
            records = listOf(cetirizine),
            entries = listOf(course),
            takenLogs = listOf(MedicationTakenLog(id = 1L, medicationEntryId = 9L, date = DAY)),
        )

        runBlocking { DeleteMedicationCourseUseCase(medications, reminders, router)(course, targetUid = null) }

        assertTrue(medications.entries.isEmpty())
        assertTrue(medications.takenLogs.isEmpty())
        assertEquals(listOf(Call.CancelDeletedEntry(course)), reminders.calls)
        assertEquals(listOf(900L), sync.medicationEntriesDeleted)
        assertEquals(listOf(DEP), sync.targetsOf("deleteMedicationEntryRemoteAwait"))
    }

    @Test
    fun `a course delete that aborts cancels no alarm and deletes nothing remotely`() {
        val course = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY)
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(course))

        assertAborts { DeleteMedicationCourseUseCase(failingWrites(medications), reminders, router)(course, null) }

        assertEquals(listOf(course), medications.entries)
        assertTrue(reminders.calls.isEmpty())
        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `a local copy is deleted with no remote delete, its alarm cancelled under the stored ids or the bare id`() {
        val course = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, remoteId = 900L)
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(course))
        val useCase = DeleteMedicationCourseUseCase(medications, reminders, router)

        runBlocking {
            useCase.deleteLocalCopy(9L)
            useCase.deleteLocalCopy(77L)
        }

        assertTrue(medications.entries.isEmpty())
        assertEquals(listOf(Call.CancelDeletedEntry(course), Call.CancelDeletedId(77L, null)), reminders.calls)
        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `a new custom medication is minted an id, stored for the person and uploaded`() {
        val medications = FakeMedicationRepository()

        val stored = runBlocking { SaveMedicationRecordUseCase(medications, router, clock)(MedicationRecord(name = "Oma", isCustom = true), targetUid = DEP) }

        assertNotEquals(0L, stored.id)
        assertEquals("a new record is recorded at the clock's time", clock.nowMillis(), stored.createdAt)
        assertEquals(listOf(stored), medications.records)
        assertEquals(DEP, stored.targetUid)
        assertEquals(listOf(stored), sync.medicationRecordsUploaded)
        assertEquals(listOf(DEP), sync.targetsOf("uploadMedicationRecord"))
    }

    @Test
    fun `a new medication that carries an id keeps it`() {
        val medications = FakeMedicationRepository()

        val stored = runBlocking { SaveMedicationRecordUseCase(medications, router, clock)(MedicationRecord(id = 77L, name = "Uus", isCustom = true), null) }

        assertEquals(77L, stored.id)
        assertEquals(listOf(stored), medications.records)
    }

    @Test
    fun `a medication named like the person's stored one updates it in place`() {
        val own = MedicationRecord(id = 40L, name = "Oma", dosage = "1", isCustom = true)
        val medications = FakeMedicationRepository(records = listOf(own))

        val stored = runBlocking {
            SaveMedicationRecordUseCase(medications, router, clock)(MedicationRecord(name = "Oma", dosage = "2", isCustom = true), null)
        }

        assertEquals(40L, stored.id)
        assertEquals("2", stored.dosage)
        assertEquals(listOf(stored), medications.records)
        assertEquals(listOf(stored), sync.medicationRecordsUploaded)
    }

    @Test
    fun `an edited medication is rewritten as the person's and uploaded`() {
        val own = MedicationRecord(id = 40L, name = "Oma", isCustom = true)
        val medications = FakeMedicationRepository(records = listOf(own))

        runBlocking { SaveMedicationRecordUseCase(medications, router, clock).update(own.copy(name = "Uus"), null) }

        assertEquals(listOf(own.copy(name = "Uus")), medications.records)
        assertEquals(listOf(own.copy(name = "Uus")), sync.medicationRecordsUploaded)
    }

    @Test
    fun `a deleted medication takes its courses along, after their alarms are cancelled, and leaves remotely`() {
        val running = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY, reminderEnabled = true)
        val other = MedicationEntry(id = 10L, medicationId = 4L, startDate = DAY, reminderEnabled = true)
        val medications = FakeMedicationRepository(records = listOf(cetirizine, MedicationRecord(id = 4L, name = "Muu")), entries = listOf(running, other))
        val coursesAtCancel = mutableListOf<List<MedicationEntry>>()
        val recording = object : IMedicationReminderScheduler by reminders {
            override fun cancelDeletedReminder(entry: MedicationEntry) {
                coursesAtCancel += medications.entries
                reminders.cancelDeletedReminder(entry)
            }
        }

        runBlocking { DeleteMedicationRecordUseCase(medications, recording, router)(cetirizine, targetUid = null) }

        assertEquals(listOf(other), medications.entries)
        assertEquals(listOf(Call.CancelDeletedEntry(running)), reminders.calls)
        assertEquals("cancelled while the course still existed", listOf(listOf(running, other)), coursesAtCancel)
        assertEquals(listOf(3L), sync.medicationRecordsDeleted)
    }

    @Test
    fun `a medication delete that aborts deletes nothing remotely`() {
        val medications = FakeMedicationRepository(records = listOf(cetirizine))

        assertAborts { DeleteMedicationRecordUseCase(failingWrites(medications), reminders, router)(cetirizine, null) }

        assertEquals(listOf(cetirizine), medications.records)
        assertTrue(sync.calls.isEmpty())
    }

    @Test
    fun `the range's logs go in one write, each deleted remotely as its fact and under a legacy id`() {
        val course = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-06-01", remoteId = 900L)
        val legacy = MedicationTakenLog(id = 5L, medicationEntryId = 9L, date = "2026-06-02")
        val fact = MedicationTakenLog(id = medicationTakenFactId(900L, "2026-06-03"), medicationEntryId = 9L, date = "2026-06-03")
        val outside = MedicationTakenLog(id = 6L, medicationEntryId = 9L, date = "2026-06-09")
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(course), takenLogs = listOf(legacy, fact, outside))

        val deleted = runBlocking {
            DeleteTakenLogsInRangeUseCase(
                medications,
                router,
                clock,
                UpdateMedicationEntryUseCase(medications, reminders, router)
            )(9L, "2026-06-01", "2026-06-05", null)
        }

        assertEquals(listOf(legacy, fact), deleted)
        assertEquals(listOf(outside), medications.takenLogs)
        assertEquals(listOf(medicationTakenFactId(900L, "2026-06-02"), 5L, fact.id), sync.takenLogsDeleted)
    }

    @Test
    fun `an unmark is the one-day range, and a day with no log deletes nothing`() {
        val course = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-06-01")
        val log = MedicationTakenLog(id = medicationTakenFactId(9L, "2026-06-02"), medicationEntryId = 9L, date = "2026-06-02")
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(course), takenLogs = listOf(log))
        val useCase = DeleteTakenLogsInRangeUseCase(medications, router, clock, UpdateMedicationEntryUseCase(medications, reminders, router))

        runBlocking {
            useCase(9L, "2026-06-03", "2026-06-03", null)
            useCase(9L, "2026-06-02", "2026-06-02", null)
        }

        assertTrue(medications.takenLogs.isEmpty())
        assertEquals(listOf(log.id), sync.takenLogsDeleted)
    }

    @Test
    fun `unmarking a one-day course's dose un-completes it by its dates, as an uploaded edit`() {
        val today = "2026-06-15"
        val oneDay = MedicationEntry(
            id = 9L,
            medicationId = 3L,
            startDate = today,
            endDate = today,
            status = MedicationStatus.COMPLETED,
            remoteId = 900L,
            reminderEnabled = true,
            reminderTime = "20:00"
        )
        val log = MedicationTakenLog(id = medicationTakenFactId(900L, today), medicationEntryId = 9L, date = today)
        val medications = FakeMedicationRepository(records = listOf(cetirizine), entries = listOf(oneDay), takenLogs = listOf(log))

        runBlocking {
            DeleteTakenLogsInRangeUseCase(
                medications,
                router,
                clock,
                UpdateMedicationEntryUseCase(medications, reminders, router)
            )(9L, today, today, null)
        }

        assertEquals(MedicationStatus.ACTIVE, medications.entries.single().status)
        assertEquals("a full upload, not a status-only write", listOf(MedicationStatus.ACTIVE), sync.medicationEntriesUploaded.map { it.status })
        assertEquals("its reminder is planned again", listOf(MedicationStatus.ACTIVE), reminders.scheduled.map { it.entry.status })
    }

    @Test
    fun `unmarking a past one-day course, or a longer course, leaves its status alone`() {
        val past = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-06-01", endDate = "2026-06-01", status = MedicationStatus.COMPLETED)
        val longer = MedicationEntry(id = 10L, medicationId = 3L, startDate = "2026-06-01", endDate = "2026-06-30", status = MedicationStatus.ACTIVE)
        val medications = FakeMedicationRepository(
            records = listOf(cetirizine),
            entries = listOf(past, longer),
            takenLogs = listOf(
                MedicationTakenLog(id = 1L, medicationEntryId = 9L, date = "2026-06-01"),
                MedicationTakenLog(id = 2L, medicationEntryId = 10L, date = "2026-06-15")
            ),
        )
        val useCase = DeleteTakenLogsInRangeUseCase(medications, router, clock, UpdateMedicationEntryUseCase(medications, reminders, router))

        runBlocking {
            useCase(9L, "2026-06-01", "2026-06-01", null)
            useCase(10L, "2026-06-15", "2026-06-15", null)
        }

        assertEquals(listOf(MedicationStatus.COMPLETED, MedicationStatus.ACTIVE), medications.entries.sortedBy { it.id }.map { it.status })
        assertTrue(sync.medicationEntriesUploaded.isEmpty())
    }

    @Test
    fun `a range delete that aborts deletes nothing remotely`() {
        val course = MedicationEntry(id = 9L, medicationId = 3L, startDate = DAY)
        val medications = FakeMedicationRepository(
            records = listOf(cetirizine),
            entries = listOf(course),
            takenLogs = listOf(MedicationTakenLog(id = 1L, medicationEntryId = 9L, date = DAY)),
        )

        assertAborts {
            DeleteTakenLogsInRangeUseCase(
                failingWrites(medications),
                router,
                clock,
                UpdateMedicationEntryUseCase(medications, reminders, router)
            )(9L, DAY, DAY, null)
        }

        assertEquals(1, medications.takenLogs.size)
        assertTrue(sync.calls.isEmpty())
    }

    private companion object {
        const val DAY = "2026-06-10"
        const val DEP = "dep-1"
    }
}
