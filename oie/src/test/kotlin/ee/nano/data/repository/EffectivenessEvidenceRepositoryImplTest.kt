package ee.nano.data.repository

import ee.nano.domain.model.*
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.SyncAuthState
import ee.nano.testsupport.stubAndroidLog
import ee.nano.testsupport.unstubAndroidLog
import io.mockk.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EffectivenessEvidenceRepositoryImplTest {

    private val diaryEntries = mockk<IDiaryEntryRepository>()
    private val dayMarks = mockk<IDayMarkRepository>()
    private val symptomCatalog = mockk<ISymptomCatalogRepository>()
    private val medicationRepo = mockk<IMedicationRepository>()
    private val syncAuth = mockk<SyncAuthState>()
    private val linkedChildrenData = mockk<LinkedChildrenData>()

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

        repository = EffectivenessEvidenceRepositoryImpl(diaryEntries, dayMarks, symptomCatalog, medicationRepo, syncAuth, linkedChildrenData)
        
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
        coEvery { medicationRepo.getAllMedicationsUnfilteredOnce() } returns emptyList()
    }

    @Test
    fun `Self target uses local repositories`() = runTest {
        coEvery { diaryEntries.getEntriesInRange(any(), any(), null) } returns listOf(mockk())
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), null) } returns emptyList()
        coEvery { medicationRepo.getMedicationTakenLogsInRange(any(), any(), null) } returns emptyList()
        coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), null) } returns emptyList()
        coEvery { medicationRepo.getMedicationEntriesInRange(any(), any(), null) } returns emptyList()
        coEvery { symptomCatalog.getAllSymptomsOnce() } returns emptyList()
        coEvery { medicationRepo.getAllMedicationsUnfilteredOnce() } returns emptyList()

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.Self)

        assertTrue(result is Result.Success)
        coVerify { diaryEntries.getEntriesInRange("2026-06-01", "2026-06-10", null) }
    }

    @Test
    fun `ManagedDependent target uses local repositories with ID`() = runTest {
        val depId = "dep_456"
        coEvery { diaryEntries.getEntriesInRange(any(), any(), depId) } returns emptyList()
        coEvery { dayMarks.getSymptomMarksInRange(any(), any(), depId) } returns emptyList()
        coEvery { medicationRepo.getMedicationTakenLogsInRange(any(), any(), depId) } returns emptyList()
        coEvery { diaryEntries.getDiarySymptomsInRange(any(), any(), depId) } returns emptyList()
        coEvery { medicationRepo.getMedicationEntriesInRange(any(), any(), depId) } returns emptyList()
        coEvery { symptomCatalog.getAllSymptomsOnce() } returns emptyList()
        coEvery { medicationRepo.getAllMedicationsUnfilteredOnce() } returns emptyList()

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.ManagedDependent(depId))

        assertTrue(result is Result.Success)
        coVerify { diaryEntries.getEntriesInRange("2026-06-01", "2026-06-10", depId) }
    }

    @Test
    fun `LinkedChild target uses sync service data`() = runTest {
        val childUid = "child_789"
        val log = MedicationTakenLog(id = 1, medicationEntryId = 10, date = "2026-06-05")

        diaryDetails.value = mapOf(childUid to emptyList())
        symptomMarks.value = mapOf(childUid to emptyList())
        medicationLogs.value = mapOf(childUid to listOf(log))
        medicationEntries.value = mapOf(childUid to emptyList())
        medicationRecords.value = mapOf(childUid to emptyList())

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.LinkedChild(childUid))

        assertTrue(result is Result.Success)
        val evidence = (result as Result.Success).data
        assertEquals(1, evidence.medicationLogs.size)
        assertEquals("2026-06-05", evidence.medicationLogs[0].date)
        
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
    fun `missing child medication snapshot allows progress and is complete`() = runTest {
        val childUid = "child_1"
        diaryDetails.value = mapOf(childUid to emptyList())
        symptomMarks.value = mapOf(childUid to emptyList())

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.LinkedChild(childUid))

        assertTrue(result is Result.Success)
        assertEquals(true, (result as Result.Success).data.isComplete)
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
        runCurrent()

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.LinkedChild(childUid))

        assertTrue(result is Result.Success)
        val evidence = (result as Result.Success).data
        assertTrue(evidence.isComplete)
        assertTrue(evidence.medicationLogs.isEmpty())
    }

    @Test
    fun `linked child evidence updates emit after initial snapshot`() = runTest {
        val update = backgroundScope.async(start = CoroutineStart.UNDISPATCHED) {
            repository.observeEvidenceChanges(PersonTarget.LinkedChild("child_1")).first()
        }
        runCurrent()

        medicationLogs.value = mapOf("child_1" to emptyList())

        assertEquals(Unit, update.await())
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

        val result = repository.getEvidenceInRange(
            "2026-06-01",
            "2026-06-10",
            PersonTarget.LinkedChild(childUid)
        ) as Result.Success

        assertEquals("Kohandatud sümptom", result.data.symptomRecords.single { it.id == 11L }.nameEt)
        assertEquals("Märgitud sümptom", result.data.symptomRecords.single { it.id == 12L }.nameEt)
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
}
