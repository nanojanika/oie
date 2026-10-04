package ee.nano.data.repository.contract

import android.database.sqlite.SQLiteConstraintException
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.AdoptedMedicationEntry
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.repository.IMedicationRepository
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

abstract class MedicationContract : RepositoryContract<IMedicationRepository>() {

    private fun record(name: String, isCustom: Boolean = false, targetUid: String? = null, id: Long = 0) =
        MedicationRecord(id = id, name = name, isCustom = isCustom, targetUid = targetUid, createdAt = 1_000L)

    private fun course(
        medicationId: Long,
        startDate: String,
        endDate: String? = null,
        targetUid: String? = null,
        status: MedicationStatus = MedicationStatus.ACTIVE,
        remoteId: Long? = null,
        id: Long = 0,
    ) = MedicationEntry(
        id = id, medicationId = medicationId, startDate = startDate, endDate = endDate, status = status,
        createdAt = 1_000L, targetUid = targetUid, remoteId = remoteId,
    )

    private fun log(entryId: Long, date: String, id: Long = 0) =
        MedicationTakenLog(id = id, medicationEntryId = entryId, date = date, takenAt = 1_000L)

    private suspend fun storedCourse(medicationId: Long, startDate: String, endDate: String? = null, targetUid: String? = null) =
        course(medicationId, startDate, endDate, targetUid).let { it.copy(id = repository.insertMedicationEntry(it)) }

    @Test
    fun `absent rows read empty or null and writes to an absent id change nothing`() = runBlocking {
        assertNull(repository.getMedicationRecord(7))
        assertNull(repository.getMedicationByName("Zyrtec", null))
        assertNull(repository.getMedicationEntry(7))
        assertNull(repository.getMedicationEntryByRemoteId(7))
        assertNull(repository.getMedicationTakenLogForDate(7, DAY, null))

        repository.updateMedication(record("Zyrtec", id = 7))
        repository.deleteMedication(record("Zyrtec", id = 7))
        repository.updateMedicationEntry(course(1, DAY, id = 7))
        repository.updateMedicationStatus(7, MedicationStatus.COMPLETED)
        repository.deleteMedicationEntry(course(1, DAY, id = 7))
        repository.deleteMedicationEntryById(7)
        repository.deleteMedicationTakenLog(log(7, DAY, id = 7))

        assertEquals(emptyList<MedicationRecord>(), repository.getAllMedicationsUnfilteredOnce())
        assertEquals(emptyList<MedicationEntry>(), repository.getActiveMedicationEntries())
        assertEquals(emptyList<MedicationTakenLog>(), repository.getMedicationTakenLogsForEntry(7))
        assertEquals(listOf<Long>(), repository.syncMedicationStatuses(DAY))
    }

    @Test
    fun `a record is read back whole under the id it returns, a stored id is skipped, and ids are not reused`() = runBlocking {
        val first = repository.insertMedication(record("Zyrtec"))
        repository.deleteMedication(record("Zyrtec", id = first))
        val second = repository.insertMedication(record("Aerius", id = 0))

        assertEquals(1L, first)
        assertEquals(2L, second)
        assertEquals(-1L, repository.insertMedication(record("Teine", id = second)))
        assertEquals(record("Aerius", id = second), repository.getMedicationRecord(second))
        assertEquals(listOf(record("Aerius", id = second)), repository.getAllMedicationsUnfilteredOnce())

        repository.updateMedication(record("Aerius", id = second).copy(dosage = "5 mg"))
        assertEquals("5 mg", repository.getMedicationRecord(second)?.dosage)
    }

    @Test
    fun `records list built-ins then the person's custom ones by name, and the flow follows writes`() = runBlocking {
        val zyrtec = repository.insertMedication(record("Zyrtec"))
        val aerius = repository.insertMedication(record("Aerius"))
        val own = repository.insertMedication(record("Minu", isCustom = true))
        val childs = repository.insertMedication(record("Lapse", isCustom = true, targetUid = "child"))

        assertEquals(listOf(aerius, zyrtec, own), repository.getAllMedicationsOnce(null).map { it.id })
        assertEquals(listOf(aerius, zyrtec, childs), repository.getAllMedicationsOnce("child").map { it.id })
        assertEquals(setOf(zyrtec, aerius, own, childs), repository.getAllMedicationsUnfilteredOnce().map { it.id }.toSet())
        assertEquals(own, repository.getMedicationByName("Minu", null)?.id)
        assertNull(repository.getMedicationByName("Lapse", null))

        repository.getAllMedications(null).map { list -> list.map { it.id } }.collectLive {
            awaitValue(listOf(aerius, zyrtec, own))
            val added = repository.insertMedication(record("Avamys", isCustom = true))
            awaitValue(listOf(aerius, zyrtec, added, own))
        }
    }

    @Test
    fun `a fresh-id insert keeps a free id, and re-mints a taken one without touching the stored row`() = runBlocking {
        val stored = repository.insertMedicationWithFreshId(record("Zyrtec"))
        val clash = repository.insertMedicationWithFreshId(record("Aerius", id = stored.id))

        assertEquals(record("Zyrtec", id = 1), stored)
        assertNotEquals(stored.id, clash.id)
        assertEquals(record("Aerius", id = clash.id), repository.getMedicationRecord(clash.id))
        assertEquals(record("Zyrtec", id = 1), repository.getMedicationRecord(1))

        val course = repository.insertMedicationEntryWithFreshId(course(stored.id, DAY))
        val courseClash = repository.insertMedicationEntryWithFreshId(course(stored.id, OTHER_DAY, id = course.id))
        assertEquals(course(stored.id, DAY, id = 1), course)
        assertNotEquals(course.id, courseClash.id)
        assertEquals(course(stored.id, DAY, id = 1), repository.getMedicationEntry(1))
        assertEquals(courseClash, repository.getMedicationEntry(courseClash.id))
    }

    @Test
    fun `adopting a record returns its own id, else a same-named one of the person, else inserts it for the person`() = runBlocking {
        val builtIn = repository.insertMedication(record("Zyrtec"))
        val childs = repository.insertMedication(record("Lapse", isCustom = true, targetUid = "child"))

        assertEquals(builtIn, repository.adoptMedicationRecord(record("Zyrtec", id = builtIn), "child"))
        assertEquals(childs, repository.adoptMedicationRecord(record("Lapse", isCustom = true, id = childs), "child"))
        val ownLapse = repository.adoptMedicationRecord(record("Lapse", isCustom = true, id = childs), null)
        assertNotEquals(childs, ownLapse)
        assertEquals(record("Lapse", isCustom = true, targetUid = null, id = ownLapse), repository.getMedicationRecord(ownLapse))
        assertEquals(ownLapse, repository.adoptMedicationRecord(record("Lapse", isCustom = true, id = 999), null))
        assertEquals(builtIn, repository.adoptMedicationRecord(record("Zyrtec", id = 555), "child"))
        assertEquals(42L, repository.adoptMedicationRecord(record("Aerius", id = 42), "child"))
        assertEquals(record("Aerius", id = 42), repository.getMedicationRecord(42))
        assertEquals(record("Lapse", isCustom = true, targetUid = "child", id = childs), repository.getMedicationRecord(childs))
    }

    @Test
    fun `resolving a record follows the adoption rule but never inserts, and a blank name matches nothing`() = runBlocking {
        val builtIn = repository.insertMedication(record("Zyrtec"))
        val childs = repository.insertMedication(record("Lapse", isCustom = true, targetUid = "child"))

        assertEquals(builtIn, repository.resolveMedicationRecordId(record("Zyrtec", id = builtIn), "child"))
        assertEquals(builtIn, repository.resolveMedicationRecordId(record("Zyrtec", id = 555), null))
        assertEquals(childs, repository.resolveMedicationRecordId(record("Lapse", isCustom = true, id = 999), "child"))
        assertNull(repository.resolveMedicationRecordId(record("Lapse", isCustom = true, id = childs), null))
        assertNull(repository.resolveMedicationRecordId(record("Aerius", id = 42), "child"))
        assertNull(repository.resolveMedicationRecordId(record("", id = 43), null))
        assertNull(repository.getMedicationRecord(42))
        assertEquals(2, repository.getAllMedicationsUnfilteredOnce().size)
    }

    @Test
    fun `a stored course id is skipped, and a course is read back by id, remote id and match`() = runBlocking {
        val med = repository.insertMedication(record("Zyrtec"))
        val own = repository.insertMedicationEntry(course(med, DAY, remoteId = 900))
        val childs = repository.insertMedicationEntry(course(med, DAY, targetUid = "child", remoteId = 901))

        assertEquals(-1L, repository.insertMedicationEntry(course(med, OTHER_DAY, id = own)))
        assertEquals(course(med, DAY, remoteId = 900, id = own), repository.getMedicationEntry(own))
        assertEquals(childs, repository.getMedicationEntryByRemoteId(901)?.id)
        assertEquals(own, repository.getMedicationEntryByMatch(med, DAY, null)?.id)
        assertEquals(childs, repository.getMedicationEntryByMatch(med, DAY, "child")?.id)
        assertNull(repository.getMedicationEntryByMatch(med, OTHER_DAY, null))
    }

    @Test
    fun `the reminder lookups match a course by remote id, or by id or remote id, for the asked person only`() = runBlocking {
        val med = repository.insertMedication(record("Zyrtec"))
        val own = repository.insertMedicationEntry(course(med, DAY, remoteId = 900))
        val childs = repository.insertMedicationEntry(course(med, DAY, targetUid = "child", remoteId = 900))

        assertEquals(own, repository.getMedicationEntryByRemoteIdAndTarget(900, null)?.id)
        assertEquals(childs, repository.getMedicationEntryByRemoteIdAndTarget(900, "child")?.id)
        assertNull(repository.getMedicationEntryByRemoteIdAndTarget(own, null))
        assertNull(repository.getMedicationEntryByRemoteIdAndTarget(900, "other"))

        assertEquals(own, repository.getMedicationEntryByFlexibleId(900, null)?.id)
        assertEquals(own, repository.getMedicationEntryByFlexibleId(own, null)?.id)
        assertEquals(childs, repository.getMedicationEntryByFlexibleId(900, "child")?.id)
        assertEquals(childs, repository.getMedicationEntryByFlexibleId(childs, "child")?.id)
        assertNull(repository.getMedicationEntryByFlexibleId(own, "child"))
        assertNull(repository.getMedicationEntryByFlexibleId(901, null))
    }

    @Test
    fun `adopting a course stores its record first, inserts it once under its remote id, then updates that course`() = runBlocking {
        val record = record("Vanema rohi", isCustom = true, id = 7_000_001)
        val first = repository.adoptMedicationEntry(course(7_000_001, DAY, targetUid = "remote", id = 900), record, "child")!!
        val again = repository.adoptMedicationEntry(course(7_000_001, OTHER_DAY, id = 900), record, "child")!!
        val unchanged = repository.adoptMedicationEntry(course(7_000_001, OTHER_DAY, id = 900), record, "child")!!

        val stored = course(7_000_001, OTHER_DAY, targetUid = "child", remoteId = 900, id = first.entry.id)
        assertEquals(course(7_000_001, DAY, targetUid = "child", remoteId = 900, id = first.entry.id), first.entry)
        assertEquals(true, first.inserted)
        assertEquals(AdoptedMedicationEntry(stored, inserted = false), again)
        assertEquals(AdoptedMedicationEntry(stored, inserted = false), unchanged)
        assertEquals(listOf(stored), repository.getAllMedicationEntriesTarget("child"))
        assertEquals(record.copy(targetUid = "child"), repository.getMedicationRecord(7_000_001))
    }

    @Test
    fun `adopting a course keeps a local course of the same medication and start, and skips an unknown medication`() = runBlocking {
        val med = repository.insertMedication(record("Nasonex"))
        val local = repository.insertMedicationEntry(course(med, DAY))

        val adopted = repository.adoptMedicationEntry(course(med, DAY, remoteId = 900, id = 5).copy(notes = "õhtul"), null, null)!!

        assertEquals(AdoptedMedicationEntry(course(med, DAY, id = local).copy(notes = "õhtul"), inserted = false), adopted)
        assertEquals(listOf(adopted.entry), repository.getAllMedicationEntriesOwn())
        assertNull(repository.adoptMedicationEntry(course(555, DAY, id = 6), null, null))
        assertEquals(listOf(adopted.entry), repository.getAllMedicationEntriesOwn())
    }

    @Test
    fun `courses read by overlap with inclusive bounds, for the asked person only`() = runBlocking {
        val med = repository.insertMedication(record("Zyrtec"))
        val ongoing = storedCourse(med, "2026-05-01")
        val endsOnStart = storedCourse(med, "2026-05-20", MONTH_START)
        val startsOnEnd = storedCourse(med, MONTH_END)
        storedCourse(med, "2026-05-01", "2026-05-31")
        storedCourse(med, "2026-07-01")
        val childs = storedCourse(med, "2026-06-10", "2026-06-12", targetUid = "child")

        assertEquals(listOf(ongoing, endsOnStart, startsOnEnd), repository.getMedicationEntriesInRange(MONTH_START, MONTH_END, null))
        assertEquals(setOf(ongoing, endsOnStart, startsOnEnd), repository.getMedicationEntriesForMonthOwn(MONTH_START, MONTH_END).toSet())
        assertEquals(listOf(childs), repository.getMedicationEntriesForMonthTarget(MONTH_START, MONTH_END, "child"))
        assertEquals(listOf(childs), repository.getMedicationEntriesInRange(MONTH_START, MONTH_END, "child"))
        assertEquals(setOf(ongoing, endsOnStart), repository.getMedicationEntriesForDate(MONTH_START, null).toSet())
        assertEquals(listOf(childs), repository.getMedicationEntriesForDate("2026-06-12", "child"))
        assertEquals(emptyList<MedicationEntry>(), repository.getMedicationEntriesForDate("2026-06-13", "child"))
    }

    @Test
    fun `all and active courses read by start date, the active ones without completed courses`() = runBlocking {
        val med = repository.insertMedication(record("Zyrtec"))
        val late = repository.insertMedicationEntry(course(med, "2026-06-20", status = MedicationStatus.PLANNED))
        val done = repository.insertMedicationEntry(course(med, "2026-05-01", "2026-05-10", status = MedicationStatus.COMPLETED))
        val early = repository.insertMedicationEntry(course(med, "2026-06-01"))
        val childs = repository.insertMedicationEntry(course(med, "2026-06-05", targetUid = "child"))
        val childsDone = repository.insertMedicationEntry(course(med, "2026-04-01", "2026-04-02", targetUid = "child", status = MedicationStatus.COMPLETED))

        assertEquals(listOf(done, early, late), repository.getAllMedicationEntriesOwn().map { it.id })
        assertEquals(listOf(childsDone, childs), repository.getAllMedicationEntriesTarget("child").map { it.id })
        assertEquals(listOf(early, late), repository.getActiveMedicationEntriesOwn().map { it.id })
        assertEquals(listOf(childs), repository.getActiveMedicationEntriesTarget("child").map { it.id })
        assertEquals(listOf(early, childs, late), repository.getActiveMedicationEntries().map { it.id })
    }

    @Test
    fun `a course update rewrites it whole and a status update changes only the status`() = runBlocking {
        val med = repository.insertMedication(record("Zyrtec"))
        val id = repository.insertMedicationEntry(course(med, DAY))

        repository.updateMedicationEntry(course(med, DAY, OTHER_DAY, remoteId = 5, id = id).copy(reminderEnabled = true, notes = "õhtul"))
        repository.updateMedicationStatus(id, MedicationStatus.PLANNED)

        val expected = course(med, DAY, OTHER_DAY, status = MedicationStatus.PLANNED, remoteId = 5, id = id)
            .copy(reminderEnabled = true, notes = "õhtul")
        assertEquals(expected, repository.getMedicationEntry(id))
    }

    @Test
    fun `syncing statuses completes ended courses, returning their ids, then activates planned courses that started`() = runBlocking {
        val med = repository.insertMedication(record("Zyrtec"))
        val ended = repository.insertMedicationEntry(course(med, "2026-06-01", "2026-06-14"))
        val endedPlanned = repository.insertMedicationEntry(course(med, "2026-06-01", "2026-06-10", targetUid = "child", status = MedicationStatus.PLANNED))
        val endsToday = repository.insertMedicationEntry(course(med, "2026-06-01", DAY, status = MedicationStatus.PLANNED))
        val startsToday = repository.insertMedicationEntry(course(med, DAY, status = MedicationStatus.PLANNED))
        val future = repository.insertMedicationEntry(course(med, OTHER_DAY, status = MedicationStatus.PLANNED))
        val alreadyDone = repository.insertMedicationEntry(course(med, "2026-05-01", "2026-05-02", status = MedicationStatus.COMPLETED))

        assertEquals(setOf(ended, endedPlanned), repository.syncMedicationStatuses(DAY).toSet())

        val statuses = listOf(ended, endedPlanned, endsToday, startsToday, future, alreadyDone).map { repository.getMedicationEntry(it)?.status }
        assertEquals(
            listOf(
                MedicationStatus.COMPLETED, MedicationStatus.COMPLETED, MedicationStatus.ACTIVE,
                MedicationStatus.ACTIVE, MedicationStatus.PLANNED, MedicationStatus.COMPLETED,
            ),
            statuses,
        )
        assertEquals(listOf<Long>(), repository.syncMedicationStatuses(DAY))
    }

    @Test
    fun `taken logs keep one per course and date, and read by course, date and range for the course's person`() = runBlocking {
        val med = repository.insertMedication(record("Zyrtec"))
        val own = storedCourse(med, MONTH_START).id
        val childs = storedCourse(med, MONTH_START, targetUid = "child").id
        val late = repository.insertMedicationTakenLog(log(own, OTHER_DAY))
        val early = repository.insertMedicationTakenLog(log(own, DAY))
        val childLog = repository.insertMedicationTakenLog(log(childs, DAY))
        val outside = repository.insertMedicationTakenLog(log(own, "2026-07-01"))

        assertEquals(-1L, repository.insertMedicationTakenLog(log(own, DAY)))
        assertEquals(-1L, repository.insertMedicationTakenLog(log(childs, "2026-06-20", id = early)))
        assertEquals(listOf(early, late, outside), repository.getMedicationTakenLogsForEntry(own).map { it.id })
        assertEquals(log(own, DAY, id = early), repository.getMedicationTakenLogForDate(own, DAY, null))
        assertNull(repository.getMedicationTakenLogForDate(own, DAY, "child"))
        assertEquals(listOf(childLog), repository.getMedicationTakenLogsForDate(DAY, "child").map { it.id })
        assertEquals(setOf(early, late), repository.getMedicationTakenLogsInRange(MONTH_START, MONTH_END, null).map { it.id }.toSet())
        assertEquals(listOf(early, late), repository.getMedicationTakenLogsForEntryInRange(own, MONTH_START, MONTH_END, null).map { it.id })
        assertEquals(emptyList<MedicationTakenLog>(), repository.getMedicationTakenLogsForEntryInRange(own, MONTH_START, MONTH_END, "child"))

        repository.deleteMedicationTakenLog(log(own, DAY, id = early))
        assertEquals(listOf(late, outside), repository.getMedicationTakenLogsForEntry(own).map { it.id })
    }

    @Test
    fun `deleting a record drops its courses and their logs, and deleting a course drops its logs`() = runBlocking {
        val gone = repository.insertMedication(record("Zyrtec"))
        val kept = repository.insertMedication(record("Aerius"))
        val goneCourse = storedCourse(gone, DAY).id
        val byEntry = storedCourse(kept, DAY).id
        val byId = storedCourse(kept, OTHER_DAY).id
        val keptCourse = storedCourse(kept, MONTH_START).id
        listOf(goneCourse, byEntry, byId, keptCourse).forEach { repository.insertMedicationTakenLog(log(it, DAY)) }

        repository.deleteMedication(record("Zyrtec", id = gone))
        repository.deleteMedicationEntry(course(kept, DAY, id = byEntry))
        repository.deleteMedicationEntryById(byId)

        assertEquals(listOf(kept), repository.getAllMedicationsUnfilteredOnce().map { it.id })
        assertEquals(listOf(keptCourse), repository.getAllMedicationEntriesOwn().map { it.id })
        assertEquals(listOf(keptCourse), repository.getMedicationTakenLogsForDate(DAY, null).map { it.medicationEntryId })
        listOf(goneCourse, byEntry, byId).forEach { assertEquals(emptyList<MedicationTakenLog>(), repository.getMedicationTakenLogsForEntry(it)) }
    }

    @Test
    fun `a course for an absent record and a log for an absent course abort on the foreign key`() = runBlocking<Unit> {
        val record = repository.insertMedication(record("Zyrtec"))
        val stored = storedCourse(record, DAY).id

        assertAborts("FOREIGN KEY constraint failed") { repository.insertMedicationEntry(course(record + 100, DAY)) }
        assertAborts("FOREIGN KEY constraint failed") { repository.insertMedicationTakenLog(log(stored + 100, DAY)) }

        assertEquals(listOf(stored), repository.getAllMedicationEntriesOwn().map { it.id })
        assertEquals(emptyList<MedicationTakenLog>(), repository.getMedicationTakenLogsForDate(DAY, null))
    }

    private fun assertAborts(message: String, write: suspend () -> Unit) {
        val thrown = assertThrows(SQLiteConstraintException::class.java) { runBlocking { write() } }
        assertTrue(thrown.message.orEmpty(), thrown.message.orEmpty().contains(message))
    }

    private companion object {
        const val DAY = "2026-06-15"
        const val OTHER_DAY = "2026-06-16"
        const val MONTH_START = "2026-06-01"
        const val MONTH_END = "2026-06-30"
    }
}
