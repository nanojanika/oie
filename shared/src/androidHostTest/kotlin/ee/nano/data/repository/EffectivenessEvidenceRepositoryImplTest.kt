package ee.nano.data.repository

import ee.nano.domain.model.*
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.SyncAuthState
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.testsupport.invoke
import ee.nano.domain.usecase.PersonRecordsReader
import ee.nano.sync.MARK_COLLECTIONS
import ee.nano.sync.SyncReadinessSource
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.stubAndroidLog
import ee.nano.testsupport.unstubAndroidLog
import io.mockk.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class EffectivenessEvidenceRepositoryImplTest {

    private val diaryEntries = mockk<IDiaryEntryRepository>()
    private val dayMarks = mockk<IDayMarkRepository>()
    private val symptomCatalog = mockk<ISymptomCatalogRepository>()
    private val medicationRepo = mockk<IMedicationRepository>()
    private val pendingCleanups = mockk<IPendingCleanupRepository>()
    private val syncAuth = mockk<SyncAuthState>()
    private val linkedChildrenData = mockk<LinkedChildrenData>()
    private val sync = FakeSyncRoles()

    private lateinit var diaryDetails: MutableStateFlow<Map<String, List<ee.nano.domain.model.DiaryEntryWithDetails>>>
    private lateinit var symptomMarks: MutableStateFlow<Map<String, List<SymptomMark>>>
    private lateinit var medicationLogs: MutableStateFlow<Map<String, List<MedicationTakenLog>>>
    private lateinit var medicationEntries: MutableStateFlow<Map<String, List<MedicationEntry>>>
    private lateinit var medicationRecords: MutableStateFlow<Map<String, List<MedicationRecord>>>
    private lateinit var evidenceErrors: MutableStateFlow<Map<String, Map<String, String>>>
    private lateinit var availableFlow: MutableStateFlow<Boolean>
    private lateinit var currentUidFlow: MutableStateFlow<String?>

    private lateinit var repository: EffectivenessEvidenceRepositoryImpl

    @After
    fun tearDown() = unstubAndroidLog()

    @Before
    fun setup() {
        stubAndroidLog()

        repository = EffectivenessEvidenceRepositoryImpl(
            PersonRecordsReader(diaryEntries, dayMarks, medicationRepo, pendingCleanups, sync, sync),
            symptomCatalog,
            medicationRepo,
            syncAuth,
            linkedChildrenData,
            SyncReadinessSource(sync, sync, sync, sync)
        )

        diaryDetails = MutableStateFlow(emptyMap())
        symptomMarks = MutableStateFlow(emptyMap())
        medicationLogs = MutableStateFlow(emptyMap())
        medicationEntries = MutableStateFlow(emptyMap())
        medicationRecords = MutableStateFlow(emptyMap())
        evidenceErrors = MutableStateFlow(emptyMap())
        availableFlow = MutableStateFlow(true)
        currentUidFlow = MutableStateFlow("user_123")

        every { linkedChildrenData.childrenDiaryDetails } returns diaryDetails
        every { linkedChildrenData.childrenSymptomMarks } returns symptomMarks
        every { linkedChildrenData.childrenMedicationTakenLogs } returns medicationLogs
        every { linkedChildrenData.childrenMedicationEntries } returns medicationEntries
        every { linkedChildrenData.childrenMedicationRecords } returns medicationRecords
        every { linkedChildrenData.childrenEvidenceErrors } returns evidenceErrors
        every { syncAuth.isAvailable } returns availableFlow
        every { syncAuth.currentUid } returns currentUidFlow

        coEvery { symptomCatalog.getAllSymptomsOnce() } returns emptyList()
        coEvery { diaryEntries.getEntriesInRange(any(), any(), any()) } returns emptyList()
        coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), any()) } returns emptyList()
        coEvery { diaryEntries.getAllergensInRange(any(), any(), any()) } returns emptyList()
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), any()) } returns emptyList()
        coEvery { medicationRepo.getMedicationTakenLogsInRange(any(), any(), any()) } returns emptyList()
        coEvery { medicationRepo.getAllMedicationEntriesOwn() } returns emptyList()
        coEvery { medicationRepo.getAllMedicationEntriesTarget(any()) } returns emptyList()
        coEvery { medicationRepo.getAllMedicationsOnce(any()) } returns emptyList()
        every { medicationRepo.observeMedicationEntries(any()) } returns flowOf(emptyList())
        every { medicationRepo.getAllMedications(any()) } returns flowOf(emptyList())
        coEvery { pendingCleanups.getPendingRemoteCleanups() } returns emptyList()
    }

    @Test
    fun `Self target uses local repositories`() = runTest {
        coEvery { diaryEntries.getEntriesInRange(any(), any(), null) } returns listOf(DiaryEntry(id = 1, date = "2026-06-02"))

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.Self)

        assertTrue(result is Result.Success)
        assertEquals(listOf(1L), (result as Result.Success).data.diaryEntries.map { it.id })
        coVerify { diaryEntries.getEntriesInRange("2026-06-01", "2026-06-10", null) }
    }

    @Test
    fun `ManagedDependent target uses local repositories with ID`() = runTest {
        val depId = "dep_456"

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.ManagedDependent(depId))

        assertTrue(result is Result.Success)
        coVerify { diaryEntries.getEntriesInRange("2026-06-01", "2026-06-10", depId) }
    }

    @Test
    fun `LinkedChild target uses sync service data`() = runTest {
        val childUid = "child_789"
        val course = MedicationEntry(id = 10, medicationId = 1, startDate = "2026-06-05")
        val record = MedicationRecord(id = 1, name = "Zyrtec")

        diaryDetails.value = mapOf(childUid to emptyList())
        symptomMarks.value = mapOf(childUid to emptyList())
        medicationLogs.value = mapOf(childUid to listOf(MedicationTakenLog(id = 1, medicationEntryId = 10, date = "2026-06-05")))
        medicationEntries.value = mapOf(childUid to listOf(course))
        medicationRecords.value = mapOf(childUid to listOf(record))

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.LinkedChild(childUid))

        assertTrue(result is Result.Success)
        val evidence = (result as Result.Success).data
        assertEquals(listOf(course), evidence.medicationEntries)
        assertEquals(listOf(record), evidence.medicationRecords)

        coVerify(exactly = 0) { diaryEntries.getEntriesInRange(any(), any(), childUid) }
    }

    @Test
    fun `linked child preserves complete Enesetunne-only snapshot in range`() = runTest {
        val childUid = "child_mark_only"
        val start = "2026-08-30"
        val end = "2026-09-01"
        val mark = SymptomMark(id = 7, date = start)
        diaryDetails.value = mapOf(childUid to emptyList())
        symptomMarks.value = mapOf(childUid to listOf(mark))
        medicationLogs.value = mapOf(childUid to emptyList())
        medicationEntries.value = mapOf(childUid to emptyList())
        medicationRecords.value = mapOf(childUid to emptyList())

        val result = repository.getEvidenceInRange(start, end, PersonTarget.LinkedChild(childUid))

        assertTrue(result is Result.Success)
        val evidence = (result as Result.Success).data
        assertTrue(evidence.isComplete)
        assertEquals(listOf(mark), evidence.symptomMarks)
        assertTrue(evidence.diaryEntries.isEmpty())
    }

    @Test
    fun `reports error when sync is not available`() = runTest {
        every { syncAuth.isAvailable } returns MutableStateFlow(false)

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.LinkedChild("child_1"))

        assertTrue(result is Result.Error)
    }

    @Test
    fun `a child's evidence is an error, never days without medication, until its courses and medications arrive`() = runTest {
        val childUid = "child_1"
        diaryDetails.value = mapOf(childUid to emptyList())
        symptomMarks.value = mapOf(childUid to emptyList())
        val target = PersonTarget.LinkedChild(childUid)

        assertTrue(repository.getEvidenceInRange("2026-06-01", "2026-06-10", target) is Result.Error)
        medicationEntries.value = mapOf(childUid to emptyList())
        assertTrue(repository.getEvidenceInRange("2026-06-01", "2026-06-10", target) is Result.Error)
        medicationRecords.value = mapOf(childUid to emptyList())
        assertEquals(true, (repository.getEvidenceInRange("2026-06-01", "2026-06-10", target) as Result.Success).data.isComplete)
    }

    @Test
    fun `a child's course resolves only with the records Kattuvused uses, never another person's custom record`() = runTest {
        val childUid = "child_1"
        val catalog = MedicationRecord(id = 1L, name = "Zyrtec", createdAt = CREATED_AT)
        val parentsOwn = MedicationRecord(id = 5L, name = "Minu sprei", isCustom = true, createdAt = CREATED_AT)
        val childsHere = MedicationRecord(id = 6L, name = "Lapse tilgad", isCustom = true, targetUid = childUid, createdAt = CREATED_AT)
        val repository = merging(FakeMedicationRepository(records = listOf(catalog, parentsOwn, childsHere)))
        diaryDetails.value = mapOf(childUid to emptyList())
        symptomMarks.value = mapOf(childUid to emptyList())
        medicationEntries.value = mapOf(childUid to listOf(1L, 5L, 6L).map { MedicationEntry(id = 100 + it, medicationId = it, startDate = "2026-06-01") })
        medicationRecords.value = mapOf(childUid to emptyList())

        val evidence = evidence(repository, PersonTarget.LinkedChild(childUid))

        assertEquals(
            "the catalog and this phone's records for the child, as CorrelationViewModel's local layer",
            listOf(1L, 6L),
            evidence.medicationRecords.map {
                it.id
            }.sorted()
        )
        val pollen = mockk<IPollenRepository>()
        coEvery { pollen.getPollenData(any(), any()) } returns emptyList()
        val day = (GetEffectivenessTimelineUseCase(pollen, repository)("2026-06-01", "2026-06-01", PersonTarget.LinkedChild(childUid)) as Result.Success)
            .data.timeline.single()
        assertEquals(listOf("Lapse tilgad", "Zyrtec"), day.medications.map { it.name })
    }

    @Test
    fun `a failed listener on a child's courses or medications is an error, not days without medication`() = runTest {
        val childUid = "child_1"
        diaryDetails.value = mapOf(childUid to emptyList())
        symptomMarks.value = mapOf(childUid to emptyList())
        listOf("medicationEntries", "medicationRecords").forEach { collection ->
            evidenceErrors.value = mapOf(childUid to mapOf(collection to "permission denied"))

            val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.LinkedChild(childUid))

            assertTrue(collection, result is Result.Error)
        }
    }

    @Test
    fun `linked child listener failure is returned as error`() = runTest {
        evidenceErrors.value = mapOf("child_1" to mapOf("symptomMarks" to "permission denied"))

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.LinkedChild("child_1"))

        assertTrue(result is Result.Error)
    }

    @Test
    fun `linked child non-critical listener failure allows progress`() = runTest {
        val childUid = "child_1"
        evidenceErrors.value = mapOf(childUid to mapOf("medicationTakenLogs" to "permission denied"))
        diaryDetails.value = mapOf(childUid to emptyList())
        symptomMarks.value = mapOf(childUid to emptyList())
        medicationEntries.value = mapOf(childUid to emptyList())
        medicationRecords.value = mapOf(childUid to emptyList())
        runCurrent()

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.LinkedChild(childUid))

        assertTrue(result is Result.Success)
        val evidence = (result as Result.Success).data
        assertTrue(evidence.isComplete)
    }

    @Test
    fun `linked child evidence updates emit after the load`() = runTest {
        val changes = changesOf(repository, PersonTarget.LinkedChild("child_1"))
        repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.LinkedChild("child_1"))
        assertEquals("nothing changed since the load", 0, changes.size)

        medicationLogs.value = mapOf("child_1" to listOf(MedicationTakenLog(id = 1, medicationEntryId = 10, date = "2026-06-05")))
        assertEquals("a dose is not read, so it starts no reload", 0, changes.size)

        medicationEntries.value = mapOf("child_1" to emptyList())

        assertEquals(1, changes.size)
    }

    @Test
    fun `linked child uses embedded symptom metadata and falls back for legacy entries`() = runTest {
        val childUid = "child_1"
        val entry = DiaryEntry(id = 7, date = "2026-06-05", overallSeverity = 3)
        diaryDetails.value = mapOf(
            childUid to listOf(
                ee.nano.domain.model.DiaryEntryWithDetails(
                    entry = entry,
                    symptoms = listOf(
                        DiarySymptom(entry.id, 11, 2),
                        DiarySymptom(entry.id, 12, 3)
                    ),
                    allergens = emptyList(),
                    symptomRecords = listOf(SymptomRecord(11, "Kohandatud sümptom", "🫁", true))
                )
            )
        )
        symptomMarks.value = mapOf(childUid to emptyList())
        medicationLogs.value = mapOf(childUid to emptyList())
        medicationEntries.value = mapOf(childUid to emptyList())
        medicationRecords.value = mapOf(childUid to emptyList())

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.LinkedChild(childUid)) as Result.Success

        assertEquals("Kohandatud sümptom", result.data.symptomRecords.single { it.id == 11L }.nameEt)
        assertEquals("Märgitud sümptom", result.data.symptomRecords.single { it.id == 12L }.nameEt)
    }

    @Test
    fun `a child's symptom numbers are matched to this device's list by name, without changing the evidence`() = runTest {
        val childUid = "child_1"
        coEvery { symptomCatalog.getAllSymptomsOnce() } returns listOf(SymptomRecord(1, "Nohu", "🤧"), SymptomRecord(2, "Köha", "😮‍💨"))
        diaryDetails.value = mapOf(childUid to listOf(synced(7L, "2026-06-05", 2L to SymptomRecord(2, "Nohu", "🤧"))))
        symptomMarks.value = mapOf(childUid to emptyList())
        medicationEntries.value = mapOf(childUid to emptyList())
        medicationRecords.value = mapOf(childUid to emptyList())

        val evidence = evidence(repository, PersonTarget.LinkedChild(childUid))

        assertEquals(mapOf(2L to 1L), evidence.localSymptomIds)
        assertEquals(listOf(2L), evidence.diarySymptoms.map { it.symptomId })
    }

    @Test
    fun `repository preserves cancellation`() = runTest {
        coEvery { diaryEntries.getEntriesInRange(any(), any(), null) } throws CancellationException("context changed")

        try {
            repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.Self)
            fail("Expected cancellation to propagate")
        } catch (_: CancellationException) {
        }
    }

    private val itch = SymptomRecord(id = 42L, nameEt = "Silmade sügelus", icon = "👁", isCustom = true)
    private val roomCatalog = FakeSymptomCatalogRepository(listOf(SymptomRecord(id = 1L, nameEt = "Aevastamine", icon = "🤧"), itch))
    private val roomMarks = FakeDayMarkRepository()
    private val roomDiary = FakeDiaryEntryRepository(dayMarks = roomMarks, catalog = roomCatalog)
    private val roomCleanups = FakePendingCleanupRepository()

    private fun merging(medications: FakeMedicationRepository = FakeMedicationRepository()) = EffectivenessEvidenceRepositoryImpl(
        PersonRecordsReader(roomDiary, roomMarks, medications, roomCleanups, sync, sync),
        roomCatalog,
        medications,
        syncAuth,
        linkedChildrenData,
        SyncReadinessSource(sync, sync, sync, sync)
    )

    private fun TestScope.changesOf(repository: EffectivenessEvidenceRepositoryImpl, target: PersonTarget): List<Unit> {
        val seen = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repository.observeEvidenceChanges(target).collect { seen += it } }
        return seen
    }

    private suspend fun evidence(repository: EffectivenessEvidenceRepositoryImpl, target: PersonTarget) =
        (repository.getEvidenceInRange("2026-06-01", "2026-06-10", target) as Result.Success).data

    private fun synced(id: Long, date: String, vararg symptoms: Pair<Long, SymptomRecord>, targetUid: String? = null) = DiaryEntryWithDetails(
        DiaryEntry(id = id, date = date, targetUid = targetUid, createdAt = CREATED_AT),
        symptoms.map { (symptomId, _) -> DiarySymptom(id, symptomId, 3) },
        emptyList(),
        symptoms.map { it.second }
    )

    private fun EffectivenessEvidence.symptomNamesByEntry(): Map<Long, List<String>> {
        val names = symptomRecords.associate { it.id to it.nameEt }
        return diarySymptoms.groupBy({ it.diaryEntryId }, { names.getValue(it.symptomId) })
    }

    @Test
    fun `the owner's evidence holds room and own-mirror records, each once`() = runTest {
        roomDiary.insertEntry(DiaryEntry(id = 5L, date = "2026-06-03", createdAt = CREATED_AT))
        roomDiary.insertDiarySymptom(DiarySymptom(5L, 42L, 2))
        roomMarks.insertSymptomMark(SymptomMark(id = 1L, date = "2026-06-02"))
        val cough = SymptomRecord(id = 42L, nameEt = "Köha", icon = "😮‍💨", isCustom = true)
        sync.remoteOwnDiaryDetails.value = listOf(
            synced(5L, "2026-06-03", 42L to itch),
            synced(6L, "2026-06-04", 42L to cough),
            synced(7L, "2026-06-20", 42L to cough)
        )
        sync.remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 1L, date = "2026-06-02"), SymptomMark(id = 2L, date = "2026-06-05"))

        val evidence = evidence(merging(), PersonTarget.Self)

        assertEquals(listOf(5L, 6L), evidence.diaryEntries.map { it.id })
        assertEquals(listOf(1L, 2L), evidence.symptomMarks.map { it.id })
        assertEquals(
            "a Room custom symptom keeps its name; the parent's same-id custom symptom is placed by its own record",
            mapOf(5L to listOf("Silmade sügelus"), 6L to listOf("Köha")),
            evidence.symptomNamesByEntry()
        )
    }

    @Test
    fun `the owner's evidence holds parent-written courses, merged with room by canonical course`() = runTest {
        val drops = MedicationRecord(id = 3L, name = "Tilgad")
        val adopted = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-05-20", remoteId = 900L)
        val medications = FakeMedicationRepository(
            records = listOf(drops),
            entries = listOf(adopted, MedicationEntry(id = 10L, medicationId = 3L, startDate = "2026-07-01")),
            takenLogs = listOf(MedicationTakenLog(id = 1L, medicationEntryId = 9L, date = "2026-06-02"))
        )
        val spray = MedicationRecord(id = 77L, name = "Nina sprei")
        sync.remoteOwnMedicationEntries.value = listOf(
            adopted.copy(id = 900L, remoteId = null),
            MedicationEntry(id = 901L, medicationId = 77L, startDate = "2026-06-04")
        )
        sync.remoteOwnMedicationRecords.value = listOf(spray)

        val evidence = evidence(merging(medications), PersonTarget.Self)

        assertEquals(
            "the courses running in the range, the adopted one once",
            listOf("2026-05-20", "2026-06-04"),
            evidence.medicationEntries.map {
                it.startDate
            }.sorted()
        )
        val names = evidence.medicationRecords.associate { it.id to it.name }
        assertEquals(listOf("Nina sprei", "Tilgad"), evidence.medicationEntries.map { names.getValue(it.medicationId) }.sorted())
    }

    @Test
    fun `a dependent's evidence merges its own mirror, not the owner's, without entries a pending cleanup rewrites`() = runTest {
        roomDiary.insertEntry(DiaryEntry(id = 5L, date = "2026-06-03", targetUid = "dep", createdAt = CREATED_AT))
        roomCleanups.insertPendingRemoteCleanup(
            PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 77L, survivorId = 5L, targetUid = "dep")
        )
        sync.dependentDiaryDetails.value = mapOf(
            "dep" to listOf(synced(77L, "2026-06-04", targetUid = "dep"), synced(8L, "2026-06-06", targetUid = "dep")),
            "other" to listOf(synced(9L, "2026-06-07", targetUid = "other"))
        )
        sync.dependentSymptomMarks.value = mapOf("dep" to listOf(SymptomMark(id = 3L, date = "2026-06-08", targetUid = "dep")))
        sync.remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 4L, date = "2026-06-09"))

        val evidence = evidence(merging(), PersonTarget.ManagedDependent("dep"))

        assertEquals(listOf(5L, 8L), evidence.diaryEntries.map { it.id })
        assertEquals(listOf(3L), evidence.symptomMarks.map { it.id })
    }

    @Test
    fun `a child's parent-written entry and course make a symptom day and a medication day on the timeline`() = runTest {
        sync.remoteOwnDiaryDetails.value = listOf(synced(6L, "2026-06-04", 42L to itch))
        sync.remoteOwnMedicationEntries.value = listOf(MedicationEntry(id = 901L, medicationId = 77L, startDate = "2026-06-01", reminderIntervalDays = 3))
        sync.remoteOwnMedicationRecords.value = listOf(MedicationRecord(id = 77L, name = "Nina sprei", isCustom = true))
        val pollen = mockk<IPollenRepository>()
        coEvery { pollen.getPollenData(any(), any()) } returns emptyList()

        val result = GetEffectivenessTimelineUseCase(pollen, merging())("2026-06-01", "2026-06-10", PersonTarget.Self)

        val timeline = (result as Result.Success).data.timeline
        val day = timeline.single { it.date == "2026-06-04" }
        assertTrue("the parent's entry with a symptom is a symptom day", day.hasSymptoms)
        assertTrue("the parent's course schedules a dose that day, a medication day", day.isMedicationDay)
        assertEquals(listOf("Nina sprei"), day.medications.map { it.name })
        assertEquals(listOf("2026-06-01", "2026-06-04", "2026-06-07", "2026-06-10"), timeline.filter { it.isMedicationDay }.map { it.date })
    }

    @Test
    fun `before the own or a dependent's mirror has arrived the evidence is incomplete, then a reload follows`() = runTest {
        val repository = merging()
        sync.currentUid.value = "me"
        sync.dependents.value = listOf(DependentPerson(id = "dep", nickname = "Isa", avatar = "👴", colorIndex = 0))
        val ownChanges = changesOf(repository, PersonTarget.Self)
        val dependentChanges = changesOf(repository, PersonTarget.ManagedDependent("dep"))

        assertEquals(false, evidence(repository, PersonTarget.Self).isComplete)
        assertEquals(false, evidence(repository, PersonTarget.ManagedDependent("dep")).isComplete)

        sync.linkedParentsSettled.value = true
        assertEquals(false, evidence(repository, PersonTarget.Self).isComplete)
        sync.settledListenerKeys.value = MARK_COLLECTIONS.mapTo(HashSet()) { "self:$it" }
        assertEquals(1, ownChanges.size)
        assertEquals(true, evidence(repository, PersonTarget.Self).isComplete)

        sync.dependentsSettled.value = true
        sync.settledListenerKeys.value = sync.settledListenerKeys.value + MARK_COLLECTIONS.map { "dependent:dep:$it" }
        assertEquals(1, dependentChanges.size)
        assertEquals(true, evidence(repository, PersonTarget.ManagedDependent("dep")).isComplete)
    }

    @Test
    fun `a Room course or medication write reloads the owner's or that dependent's comparison, an upload's stamp does not`() = runTest {
        val zyrtec = MedicationRecord(id = 1L, name = "Zyrtec", createdAt = CREATED_AT)
        val medications = FakeMedicationRepository(records = listOf(zyrtec))
        val repository = merging(medications)
        val own = changesOf(repository, PersonTarget.Self)
        val dependent = changesOf(repository, PersonTarget.ManagedDependent("dep"))
        evidence(repository, PersonTarget.Self)
        evidence(repository, PersonTarget.ManagedDependent("dep"))

        val course = medications.insertMedicationEntryWithFreshId(MedicationEntry(medicationId = 1L, startDate = "2026-06-01", createdAt = CREATED_AT))
        assertEquals("the owner's new course", 1, own.size)
        assertEquals("not the dependent's", 0, dependent.size)
        medications.updateMedicationEntry(course.copy(syncState = SyncState.SYNCED, updatedAt = 1_700_000_000_000L))
        assertEquals("an upload marking it synced is no change", 1, own.size)
        medications.updateMedicationEntry(course.copy(reminderIntervalDays = 2))
        assertEquals("a schedule edit", 2, own.size)

        medications.insertMedicationEntryWithFreshId(MedicationEntry(medicationId = 1L, startDate = "2026-06-03", targetUid = "dep", createdAt = CREATED_AT))
        assertEquals("the dependent's new course", 1, dependent.size)
        assertEquals(2, own.size)
    }

    @Test
    fun `each mirror flow the comparison reads reloads its own person only, and an echo does not`() = runTest {
        val repository = merging()
        val own = changesOf(repository, PersonTarget.Self)
        val dependent = changesOf(repository, PersonTarget.ManagedDependent("dep"))
        evidence(repository, PersonTarget.Self)
        evidence(repository, PersonTarget.ManagedDependent("dep"))

        val course = MedicationEntry(id = 901L, medicationId = 77L, startDate = "2026-06-01")
        sync.remoteOwnMedicationEntries.value = listOf(course)
        assertEquals("a course", 1, own.size)
        sync.remoteOwnMedicationRecords.value = listOf(MedicationRecord(id = 77L, name = "Nina sprei"))
        assertEquals("a medication record", 2, own.size)
        sync.remoteOwnMedicationTakenLogs.value = listOf(MedicationTakenLog(id = 3L, medicationEntryId = 901L, date = "2026-06-04"))
        assertEquals("a dose is not read, so it starts no reload", 2, own.size)
        sync.remoteOwnMedicationEntries.value = listOf(course.copy(updatedAt = 1_700_000_000_000L))
        assertEquals("the server's stamp on the same course is an echo", 2, own.size)
        sync.remoteOwnMedicationEntries.value = listOf(course.copy(createdAt = 1_800_000_000_000L))
        assertEquals("the same course mapped again with a fresh creation time is an echo", 2, own.size)
        assertEquals("the owner's changes are not the dependent's", 0, dependent.size)

        sync.dependentSymptomMarks.value = mapOf("other" to listOf(SymptomMark(id = 1L, date = "2026-06-02")))
        assertEquals("another dependent's change", 0, dependent.size)
        sync.dependentMedicationTakenLogs.value = mapOf("dep" to listOf(MedicationTakenLog(id = 4L, medicationEntryId = 1L, date = "2026-06-02")))
        assertEquals("this dependent's dose is not read", 0, dependent.size)
        sync.dependentMedicationEntries.value = mapOf("dep" to listOf(MedicationEntry(id = 5L, medicationId = 1L, startDate = "2026-06-02", targetUid = "dep")))
        assertEquals("this dependent's course", 1, dependent.size)
        assertEquals("the dependent's changes are not the owner's", 2, own.size)
    }

    @Test
    fun `a dependent removed or being deleted elsewhere is read from room at once, not waited for`() = runTest {
        roomDiary.insertEntry(DiaryEntry(id = 5L, date = "2026-06-03", targetUid = "dep", createdAt = CREATED_AT))
        val repository = merging()
        sync.currentUid.value = "me"
        sync.dependents.value = listOf(DependentPerson(id = "dep", nickname = "Isa", avatar = "👴", colorIndex = 0))
        sync.dependentsSettled.value = true
        val changes = changesOf(repository, PersonTarget.ManagedDependent("dep"))
        assertEquals("listed, its collections not settled: still waiting", false, evidence(repository, PersonTarget.ManagedDependent("dep")).isComplete)

        sync.dependents.value = emptyList()

        assertEquals(1, changes.size)
        val evidence = evidence(repository, PersonTarget.ManagedDependent("dep"))
        assertEquals(true, evidence.isComplete)
        assertEquals(listOf(5L), evidence.diaryEntries.map { it.id })
    }

    @Test
    fun `when the cloud does not answer the owner's and a dependent's device records are read after a short wait`() = runTest {
        roomDiary.insertEntry(DiaryEntry(id = 1L, date = "2026-06-02", createdAt = CREATED_AT))
        roomDiary.insertEntry(DiaryEntry(id = 5L, date = "2026-06-03", targetUid = "dep", createdAt = CREATED_AT))
        val repository = merging()
        sync.currentUid.value = "me"
        sync.dependents.value = listOf(DependentPerson(id = "dep", nickname = "Isa", avatar = "👴", colorIndex = 0))

        val own = evidence(repository, PersonTarget.Self)
        assertEquals(listOf(1L), own.diaryEntries.map { it.id })
        assertEquals(false, own.isComplete)
        assertEquals(CLOUD_ANSWER_WAIT.inWholeMilliseconds, testScheduler.currentTime)

        val dependent = evidence(repository, PersonTarget.ManagedDependent("dep"))
        assertEquals(listOf(5L), dependent.diaryEntries.map { it.id })
        assertEquals(false, dependent.isComplete)
        assertEquals("each person is waited for", 2 * CLOUD_ANSWER_WAIT.inWholeMilliseconds, testScheduler.currentTime)
    }

    @Test
    fun `a cloud that did not answer is not waited for again until it has answered`() = runTest {
        val repository = merging()
        sync.currentUid.value = "me"
        val changes = changesOf(repository, PersonTarget.Self)
        evidence(repository, PersonTarget.Self)
        roomDiary.insertEntry(DiaryEntry(id = 1L, date = "2026-06-02", createdAt = CREATED_AT))

        assertEquals(listOf(1L), evidence(repository, PersonTarget.Self).diaryEntries.map { it.id })
        assertEquals("no second wait", CLOUD_ANSWER_WAIT.inWholeMilliseconds, testScheduler.currentTime)

        sync.linkedParentsSettled.value = true
        sync.settledListenerKeys.value = MARK_COLLECTIONS.mapTo(HashSet()) { "self:$it" }
        assertEquals("the answer reloads by itself", 1, changes.size)
        assertEquals(true, evidence(repository, PersonTarget.Self).isComplete)

        sync.settledListenerKeys.value = emptySet()
        assertEquals(false, evidence(repository, PersonTarget.Self).isComplete)
        assertEquals("waited for afresh after an answer", 2 * CLOUD_ANSWER_WAIT.inWholeMilliseconds, testScheduler.currentTime)
    }

    @Test
    fun `an answer during the wait ends it with complete evidence`() = runTest {
        val repository = merging()
        sync.currentUid.value = "me"
        backgroundScope.launch {
            delay(1.seconds)
            sync.linkedParentsSettled.value = true
            sync.settledListenerKeys.value = MARK_COLLECTIONS.mapTo(HashSet()) { "self:$it" }
        }

        assertEquals(true, evidence(repository, PersonTarget.Self).isComplete)
        assertEquals(1_000L, testScheduler.currentTime)
    }

    @Test
    fun `a change between subscribing and loading still reloads`() = runTest {
        val repository = merging()
        val own = changesOf(repository, PersonTarget.Self)
        sync.remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 2L, date = "2026-06-05"))
        assertEquals(0, own.size)
        evidence(repository, PersonTarget.Self)
        assertEquals(0, own.size)
        sync.remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 3L, date = "2026-06-06"))
        assertEquals(1, own.size)
    }

    private companion object {
        const val CREATED_AT = 1_780_000_000_000L
    }
}
