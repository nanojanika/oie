package ee.nano.data.repository.contract

import androidx.sqlite.SQLiteException
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.AdoptedMedicationEntry
import ee.nano.domain.model.SyncState
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.repository.IMedicationRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

abstract class MedicationContract : RepositoryContract<IMedicationRepository>() {

    private fun record(name: String, isCustom: Boolean = false, targetUid: String? = null, id: Long = 0) =
        MedicationRecord(
            id = id,
            name = name,
            isCustom = isCustom,
            targetUid = targetUid,
            createdAt = 1_000L,
            syncState = SyncState.PENDING,
            updatedAt = CONTRACT_STAMP
        )

    private fun course(
        medicationId: Long,
        startDate: String,
        endDate: String? = null,
        targetUid: String? = null,
        status: MedicationStatus = MedicationStatus.ACTIVE,
        remoteId: Long? = null,
        id: Long = 0,
    ) = MedicationEntry(
        id = id,
        medicationId = medicationId,
        startDate = startDate,
        endDate = endDate,
        status = status,
        createdAt = 1_000L,
        targetUid = targetUid,
        remoteId = remoteId,
        syncState = SyncState.PENDING,
        updatedAt = CONTRACT_STAMP,
    )

    private fun log(entryId: Long, date: String, id: Long = 0) =
        MedicationTakenLog(id = id, medicationEntryId = entryId, date = date, takenAt = 1_000L, syncState = SyncState.PENDING, updatedAt = CONTRACT_STAMP)

    private suspend fun insertRecord(medication: MedicationRecord): Long = repository.insertMedicationWithFreshId(medication).id

    private suspend fun insertCourse(entry: MedicationEntry): Long = repository.insertMedicationEntryWithFreshId(entry).id

    private suspend fun storedCourse(medicationId: Long, startDate: String, endDate: String? = null, targetUid: String? = null) =
        course(medicationId, startDate, endDate, targetUid).let { it.copy(id = insertCourse(it)) }

    @Test
    fun `absent rows read empty or null and writes to an absent id change nothing`() = runTest {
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
        assertEquals(emptyList<MedicationEntry>(), repository.getActiveMedicationEntries(DAY))
        assertEquals(emptyList<MedicationEntry>(), repository.getUncompletedMedicationEntries())
        assertEquals(emptyList<MedicationTakenLog>(), repository.getMedicationTakenLogsInRange(MONTH_START, MONTH_END, null))
    }

    @Test
    fun `a record is read back whole under the id it returns - and ids are not reused`() = runTest {
        val first = insertRecord(record("Zyrtec"))
        repository.deleteMedication(record("Zyrtec", id = first))
        val second = insertRecord(record("Aerius", id = 0))

        assertEquals(1L, first)
        assertEquals(2L, second)
        assertEquals(record("Aerius", id = second), repository.getMedicationRecord(second))
        assertEquals(listOf(record("Aerius", id = second)), repository.getAllMedicationsUnfilteredOnce())

        repository.updateMedication(record("Aerius", id = second).copy(dosage = "5 mg"))
        assertEquals("5 mg", repository.getMedicationRecord(second)?.dosage)
    }

    @Test
    fun `records list built-ins then the person's custom ones by name - and the flow follows writes`() = runTest {
        val zyrtec = insertRecord(record("Zyrtec"))
        val aerius = insertRecord(record("Aerius"))
        val own = insertRecord(record("Minu", isCustom = true))
        val childs = insertRecord(record("Lapse", isCustom = true, targetUid = "child"))

        assertEquals(listOf(aerius, zyrtec, own), repository.getAllMedicationsOnce(null).map { it.id })
        assertEquals(listOf(aerius, zyrtec, childs), repository.getAllMedicationsOnce("child").map { it.id })
        assertEquals(setOf(zyrtec, aerius, own, childs), repository.getAllMedicationsUnfilteredOnce().map { it.id }.toSet())
        assertEquals(own, repository.getMedicationByName("Minu", null)?.id)
        assertNull(repository.getMedicationByName("Lapse", null))

        repository.getAllMedications(null).map { list -> list.map { it.id } }.collectLive {
            awaitValue(listOf(aerius, zyrtec, own))
            val added = insertRecord(record("Avamys", isCustom = true))
            awaitValue(listOf(aerius, zyrtec, added, own))
        }
    }

    @Test
    fun `a fresh-id insert keeps a free id - and re-mints a taken one without touching the stored row`() = runTest {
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
    fun `a course and its doses are stored together - under a fresh id when its own is taken`() = runTest {
        val medicationId = insertRecord(record("Aerius"))
        val first = repository.insertMedicationEntryWithFreshId(course(medicationId, DAY))

        val restored = repository.insertCourseWithTakenLogs(
            course(medicationId, OTHER_DAY, id = first.id),
            listOf(log(first.id, DAY), log(first.id, OTHER_DAY))
        )

        assertTrue(restored.id != first.id)
        assertEquals(listOf(DAY, OTHER_DAY), listOf(DAY, OTHER_DAY).filter { repository.getMedicationTakenLogForDate(restored.id, it, null) != null })
        assertNull(repository.getMedicationTakenLogForDate(first.id, DAY, null))
    }

    @Test
    fun `adopting a record returns its own id - else a same-named one of the person - else inserts it for the person`() = runTest {
        val builtIn = insertRecord(record("Zyrtec"))
        val childs = insertRecord(record("Lapse", isCustom = true, targetUid = "child"))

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
    fun `resolving a record follows the adoption rule but never inserts - and a blank name matches nothing`() = runTest {
        val builtIn = insertRecord(record("Zyrtec"))
        val childs = insertRecord(record("Lapse", isCustom = true, targetUid = "child"))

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
    fun `a course is read back by id - remote id and match`() = runTest {
        val med = insertRecord(record("Zyrtec"))
        val own = insertCourse(course(med, DAY, remoteId = 900))
        val childs = insertCourse(course(med, DAY, targetUid = "child", remoteId = 901))

        assertEquals(course(med, DAY, remoteId = 900, id = own), repository.getMedicationEntry(own))
        assertEquals(childs, repository.getMedicationEntryByRemoteId(901)?.id)
        assertEquals(own, repository.getMedicationEntryByMatch(med, DAY, null)?.id)
        assertEquals(childs, repository.getMedicationEntryByMatch(med, DAY, "child")?.id)
        assertNull(repository.getMedicationEntryByMatch(med, OTHER_DAY, null))
    }

    @Test
    fun `the person's courses flow by start date and follow a course write`() = runTest {
        val med = insertRecord(record("Zyrtec"))
        val later = insertCourse(course(med, OTHER_DAY))
        insertCourse(course(med, DAY, targetUid = "child"))

        repository.observeMedicationEntries(null).map { list -> list.map { it.id } }.collectLive {
            awaitValue(listOf(later))
            val earlier = insertCourse(course(med, DAY))
            awaitValue(listOf(earlier, later))
            repository.deleteMedicationEntryById(later)
            awaitValue(listOf(earlier))
        }
        assertEquals(1, repository.observeMedicationEntries("child").first().size)
    }

    @Test
    fun `a range delete removes the course's logs in the range for the person and returns them by date`() = runTest {
        val med = insertRecord(record("Zyrtec"))
        val own = insertCourse(course(med, DAY))
        val other = insertCourse(course(med, OTHER_DAY))
        val childs = insertCourse(course(med, DAY, targetUid = "child"))
        listOf("2026-06-03", "2026-06-01", "2026-06-20").forEach { repository.insertMedicationTakenLog(log(own, it)) }
        repository.insertMedicationTakenLog(log(other, "2026-06-02"))
        repository.insertMedicationTakenLog(log(childs, "2026-06-02"))

        assertEquals(emptyList<MedicationTakenLog>(), repository.deleteMedicationTakenLogsForEntryInRange(own, "2026-06-01", "2026-06-10", "child"))
        val removed = repository.deleteMedicationTakenLogsForEntryInRange(own, "2026-06-01", "2026-06-10", null)

        assertEquals(listOf("2026-06-01", "2026-06-03"), removed.map { it.date })
        assertEquals(listOf("2026-06-20"), repository.getMedicationTakenLogsForEntryInRange(own, "2026-06-01", "2026-06-30", null).map { it.date })
        assertEquals(1, repository.getMedicationTakenLogsForEntryInRange(other, "2026-06-01", "2026-06-30", null).size)
        assertEquals(1, repository.getMedicationTakenLogsForEntryInRange(childs, "2026-06-01", "2026-06-30", "child").size)
    }

    @Test
    fun `a save by match updates the matching course in place and inserts any other`() = runTest {
        val med = insertRecord(record("Zyrtec"))
        val stored = checkNotNull(repository.getMedicationEntry(insertCourse(course(med, DAY, remoteId = 900))))

        val over = repository.saveMedicationEntryByMatch(course(med, DAY, endDate = OTHER_DAY))
        assertEquals(stored, over.replaced)
        assertEquals(stored.id, over.entry.id)
        assertEquals(900L, over.entry.remoteId)
        assertEquals(OTHER_DAY, repository.getMedicationEntry(stored.id)?.endDate)
        assertEquals(900L, repository.getMedicationEntry(stored.id)?.remoteId)

        val other = repository.saveMedicationEntryByMatch(course(med, DAY, targetUid = "child"))
        assertNull(other.replaced)
        assertNotEquals(0L, other.entry.id)
        assertNotEquals(stored.id, other.entry.id)
        assertEquals("child", repository.getMedicationEntry(other.entry.id)?.targetUid)

        val keyed = repository.saveMedicationEntryByMatch(course(med, OTHER_DAY, id = 77))
        assertNull(keyed.replaced)
        assertEquals(77L, keyed.entry.id)

        val taken = repository.saveMedicationEntryByMatch(course(med, "2026-01-01", id = stored.id))
        assertNull(taken.replaced)
        assertTrue(taken.entry.id != stored.id && taken.entry.id != 0L)
        assertEquals(DAY, repository.getMedicationEntry(stored.id)?.startDate)
        assertEquals(setOf(stored.id, 77L, taken.entry.id), repository.getAllMedicationEntriesOwn().map { it.id }.toSet())
        assertEquals(listOf(other.entry.id), repository.getAllMedicationEntriesTarget("child").map { it.id })
    }

    @Test
    fun `the reminder lookups match a course by remote id - or by id or remote id - for the asked person only`() = runTest {
        val med = insertRecord(record("Zyrtec"))
        val own = insertCourse(course(med, DAY, remoteId = 900))
        val childs = insertCourse(course(med, DAY, targetUid = "child", remoteId = 900))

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
    fun `adopting a course stores its record first - inserts it once under its remote id - then updates that course`() = runTest {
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
    fun `this phone's own course echoed back takes no remote id - another phone's course under its id is a course of its own`() = runTest {
        val record = record("Oma rohi", isCustom = true, id = 7_000_003)
        repository.adoptMedicationRecord(record, null)
        val own = repository.insertMedicationEntryWithFreshId(course(7_000_003, DAY, id = 905).copy(createdAt = 5L))

        val echo = repository.adoptMedicationEntry(own.copy(remoteId = null), record, null)!!
        assertEquals(own.id, echo.entry.id)
        assertNull(repository.getMedicationEntry(own.id)!!.remoteId)

        val other = repository.adoptMedicationEntry(course(7_000_003, OTHER_DAY, id = 905).copy(createdAt = 6L), record, null)!!
        assertEquals(true, other.inserted)
        assertEquals(905L, other.entry.remoteId)
        assertEquals(2, repository.getAllMedicationEntriesOwn().size)
        assertEquals(DAY, repository.getMedicationEntry(own.id)!!.startDate)
    }

    @Test
    fun `adopting the same copy under another stamp gives a synced course the server's stamp`() = runTest {
        val record = record("Vanema rohi", isCustom = true, id = 7_000_002)
        val synced = course(7_000_002, DAY, id = 901).copy(syncState = SyncState.SYNCED)
        val first = repository.adoptMedicationEntry(synced.copy(updatedAt = 10L), record, null)!!

        val restamped = repository.adoptMedicationEntry(synced.copy(updatedAt = 20L), record, null)!!

        assertEquals(20L, restamped.entry.updatedAt)
        assertEquals(20L, repository.getMedicationEntry(first.entry.id)!!.updatedAt)
    }

    @Test
    fun `adopting a course keeps a local course of the same medication and start - and skips an unknown medication`() = runTest {
        val med = insertRecord(record("Nasonex"))
        val local = insertCourse(course(med, DAY))

        val adopted = repository.adoptMedicationEntry(course(med, DAY, remoteId = 900, id = 5).copy(notes = "õhtul"), null, null)!!

        assertEquals(AdoptedMedicationEntry(course(med, DAY, id = local).copy(notes = "õhtul"), inserted = false), adopted)
        assertEquals(listOf(adopted.entry), repository.getAllMedicationEntriesOwn())
        assertNull(repository.adoptMedicationEntry(course(555, DAY, id = 6), null, null))
        assertEquals(listOf(adopted.entry), repository.getAllMedicationEntriesOwn())
    }

    @Test
    fun `courses read by overlap with inclusive bounds - for the asked person only`() = runTest {
        val med = insertRecord(record("Zyrtec"))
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
    fun `a course spanning the whole month is read for the month and on its first - middle and last day`() = runTest {
        val med = insertRecord(record("Zyrtec"))
        val spanning = storedCourse(med, "2026-05-20", "2026-07-10")
        val childs = storedCourse(med, "2026-05-01", "2026-07-31", targetUid = "child")

        assertEquals(listOf(spanning), repository.getMedicationEntriesForMonthOwn(MONTH_START, MONTH_END))
        assertEquals(listOf(childs), repository.getMedicationEntriesForMonthTarget(MONTH_START, MONTH_END, "child"))
        assertEquals(listOf(spanning), repository.getMedicationEntriesInRange(MONTH_START, MONTH_END, null))
        listOf(MONTH_START, DAY, MONTH_END).forEach { assertEquals(listOf(spanning), repository.getMedicationEntriesForDate(it, null)) }
    }

    @Test
    fun `an active course past its end date leaves the active reads without a status write - and date reads stop at its end`() = runTest {
        val med = insertRecord(record("Zyrtec"))
        val overdue = insertCourse(course(med, MONTH_START, "2026-06-10"))
        val childsOverdue = insertCourse(course(med, MONTH_START, "2026-06-10", targetUid = "child"))

        assertEquals(listOf(overdue), repository.getActiveMedicationEntriesOwn("2026-06-10").map { it.id })
        assertEquals(listOf(childsOverdue), repository.getActiveMedicationEntriesTarget("child", "2026-06-10").map { it.id })
        assertEquals(emptyList<MedicationEntry>(), repository.getActiveMedicationEntriesOwn(DAY))
        assertEquals(emptyList<MedicationEntry>(), repository.getActiveMedicationEntriesTarget("child", DAY))
        assertEquals(emptyList<MedicationEntry>(), repository.getActiveMedicationEntries(DAY))
        assertEquals(setOf(overdue, childsOverdue), repository.getUncompletedMedicationEntries().map { it.id }.toSet())
        assertEquals(MedicationStatus.ACTIVE, repository.getMedicationEntry(overdue)?.status)
        assertEquals(emptyList<MedicationEntry>(), repository.getMedicationEntriesForDate(DAY, null))
        assertEquals(listOf(overdue), repository.getMedicationEntriesForDate("2026-06-10", null).map { it.id })
    }

    @Test
    fun `a name lookup finds the asked person's record only - built-ins for self`() = runTest {
        val builtIn = insertRecord(record("Zyrtec"))
        val own = insertRecord(record("Kreem", isCustom = true))
        val childs = insertRecord(record("Kreem", isCustom = true, targetUid = "child"))
        val deps = insertRecord(record("Sprei", isCustom = true, targetUid = "dep"))

        assertEquals(own, repository.getMedicationByName("Kreem", null)?.id)
        assertEquals(childs, repository.getMedicationByName("Kreem", "child")?.id)
        assertEquals(deps, repository.getMedicationByName("Sprei", "dep")?.id)
        assertNull(repository.getMedicationByName("Sprei", "child"))
        assertNull(repository.getMedicationByName("Sprei", null))
        assertEquals(builtIn, repository.getMedicationByName("Zyrtec", null)?.id)
        assertNull(repository.getMedicationByName("Zyrtec", "child"))
    }

    @Test
    fun `all and active courses read by start date - the active ones without completed courses`() = runTest {
        val med = insertRecord(record("Zyrtec"))
        val late = insertCourse(course(med, "2026-06-20", status = MedicationStatus.PLANNED))
        val done = insertCourse(course(med, "2026-05-01", "2026-05-10", status = MedicationStatus.COMPLETED))
        val early = insertCourse(course(med, "2026-06-01"))
        val childs = insertCourse(course(med, "2026-06-05", targetUid = "child"))
        val childsDone = insertCourse(course(med, "2026-04-01", "2026-04-02", targetUid = "child", status = MedicationStatus.COMPLETED))

        assertEquals(listOf(done, early, late), repository.getAllMedicationEntriesOwn().map { it.id })
        assertEquals(listOf(childsDone, childs), repository.getAllMedicationEntriesTarget("child").map { it.id })
        assertEquals(listOf(early, late), repository.getActiveMedicationEntriesOwn(DAY).map { it.id })
        assertEquals(listOf(childs), repository.getActiveMedicationEntriesTarget("child", DAY).map { it.id })
        assertEquals(listOf(early, childs, late), repository.getActiveMedicationEntries(DAY).map { it.id })
    }

    @Test
    fun `a course update rewrites it whole and a status update changes only the status`() = runTest {
        val med = insertRecord(record("Zyrtec"))
        val id = insertCourse(course(med, DAY))

        repository.updateMedicationEntry(course(med, DAY, OTHER_DAY, remoteId = 5, id = id).copy(reminderEnabled = true, notes = "õhtul"))
        repository.updateMedicationStatus(id, MedicationStatus.PLANNED)

        val expected = course(med, DAY, OTHER_DAY, status = MedicationStatus.PLANNED, remoteId = 5, id = id)
            .copy(reminderEnabled = true, notes = "õhtul")
        assertEquals(expected, repository.getMedicationEntry(id))
    }

    @Test
    fun `the uncompleted read has every course not stored completed - ended or not - everyone's - by start date`() = runTest {
        val med = insertRecord(record("Zyrtec"))
        val future = insertCourse(course(med, OTHER_DAY, status = MedicationStatus.PLANNED))
        val ended = insertCourse(course(med, "2026-06-01", "2026-06-14"))
        val endedPlanned = insertCourse(course(med, "2026-06-02", "2026-06-10", targetUid = "child", status = MedicationStatus.PLANNED))
        insertCourse(course(med, "2026-05-01", "2026-05-02", status = MedicationStatus.COMPLETED))
        val running = insertCourse(course(med, "2026-06-03"))

        assertEquals(listOf(ended, endedPlanned, running, future), repository.getUncompletedMedicationEntries().map { it.id })
    }

    @Test
    fun `taken logs keep one per course and date - and read by course - date and range for the course's person`() = runTest {
        val med = insertRecord(record("Zyrtec"))
        val own = storedCourse(med, MONTH_START).id
        val childs = storedCourse(med, MONTH_START, targetUid = "child").id
        val late = repository.insertMedicationTakenLog(log(own, OTHER_DAY))
        val early = repository.insertMedicationTakenLog(log(own, DAY))
        val childLog = repository.insertMedicationTakenLog(log(childs, DAY))
        val outside = repository.insertMedicationTakenLog(log(own, "2026-07-01"))

        assertEquals(-1L, repository.insertMedicationTakenLog(log(own, DAY)))
        assertEquals(-1L, repository.insertMedicationTakenLog(log(childs, "2026-06-20", id = early)))
        assertEquals(listOf(early, late, outside), repository.getMedicationTakenLogsForEntryInRange(own, YEAR_START, YEAR_END, null).map { it.id })
        assertEquals(log(own, DAY, id = early), repository.getMedicationTakenLogForDate(own, DAY, null))
        assertNull(repository.getMedicationTakenLogForDate(own, DAY, "child"))
        assertEquals(listOf(childLog), repository.getMedicationTakenLogsForDate(DAY, "child").map { it.id })
        assertEquals(setOf(early, late), repository.getMedicationTakenLogsInRange(MONTH_START, MONTH_END, null).map { it.id }.toSet())
        assertEquals(listOf(early, late), repository.getMedicationTakenLogsForEntryInRange(own, MONTH_START, MONTH_END, null).map { it.id })
        assertEquals(emptyList<MedicationTakenLog>(), repository.getMedicationTakenLogsForEntryInRange(own, MONTH_START, MONTH_END, "child"))

        repository.deleteMedicationTakenLog(log(own, DAY, id = early))
        assertEquals(listOf(late, outside), repository.getMedicationTakenLogsForEntryInRange(own, YEAR_START, YEAR_END, null).map { it.id })
    }

    @Test
    fun `deleting a record drops its courses and their logs - and deleting a course drops its logs`() = runTest {
        val gone = insertRecord(record("Zyrtec"))
        val kept = insertRecord(record("Aerius"))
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
        listOf(goneCourse, byEntry, byId).forEach { insertCourse(course(kept, MONTH_START, id = it)) }
        listOf(goneCourse, byEntry, byId).forEach {
            assertEquals(emptyList<MedicationTakenLog>(), repository.getMedicationTakenLogsForEntryInRange(it, YEAR_START, YEAR_END, null))
        }
    }

    @Test
    fun `a course for an absent record and a log for an absent course abort on the foreign key`() = runTest {
        val record = insertRecord(record("Zyrtec"))
        val stored = storedCourse(record, DAY).id

        assertAborts("FOREIGN KEY constraint failed") { insertCourse(course(record + 100, DAY)) }
        assertAborts("FOREIGN KEY constraint failed") { repository.insertMedicationTakenLog(log(stored + 100, DAY)) }

        assertEquals(listOf(stored), repository.getAllMedicationEntriesOwn().map { it.id })
        assertEquals(emptyList<MedicationTakenLog>(), repository.getMedicationTakenLogsForDate(DAY, null))
    }

    private suspend fun assertAborts(message: String, write: suspend () -> Unit) {
        val thrown = assertFailsWith<SQLiteException> { write() }
        assertTrue(thrown.message.orEmpty().contains(message), thrown.message.orEmpty())
    }

    private companion object {
        const val DAY = "2026-06-15"
        const val OTHER_DAY = "2026-06-16"
        const val MONTH_START = "2026-06-01"
        const val MONTH_END = "2026-06-30"
        const val YEAR_START = "2026-01-01"
        const val YEAR_END = "2026-12-31"
    }
}
