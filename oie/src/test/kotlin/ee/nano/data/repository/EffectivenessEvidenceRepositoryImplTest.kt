package ee.nano.data.repository

import ee.nano.domain.model.*
import ee.nano.domain.repository.IDiaryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.sync.SyncService
import io.mockk.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class EffectivenessEvidenceRepositoryImplTest {

    private val diaryRepo = mockk<IDiaryRepository>()
    private val medicationRepo = mockk<IMedicationRepository>()
    private val syncService = mockk<SyncService>()
    
    private lateinit var repository: EffectivenessEvidenceRepositoryImpl

    @Before
    fun setup() {
        repository = EffectivenessEvidenceRepositoryImpl(diaryRepo, medicationRepo, syncService)
        
        every { syncService.childrenDiaryDetails } returns MutableStateFlow(emptyMap())
        every { syncService.childrenSymptomMarks } returns MutableStateFlow(emptyMap())
        every { syncService.childrenMedicationTakenLogs } returns MutableStateFlow(emptyMap())
        every { syncService.childrenMedicationEntries } returns MutableStateFlow(emptyMap())
        every { syncService.childrenMedicationRecords } returns MutableStateFlow(emptyMap())
        every { syncService.isAvailable } returns MutableStateFlow(true)
        every { syncService.currentUid } returns MutableStateFlow("user_123")
    }

    @Test
    fun `Self target uses local repositories`() = runTest {
        coEvery { diaryRepo.getEntriesInRange(any(), any(), null) } returns listOf(mockk())
        coEvery { diaryRepo.getSymptomMarksInRange(any(), any(), null) } returns emptyList()
        coEvery { medicationRepo.getMedicationTakenLogsInRange(any(), any(), null) } returns emptyList()
        coEvery { diaryRepo.getDiarySymptomsInRange(any(), any(), null) } returns emptyList()
        coEvery { medicationRepo.getMedicationEntriesInRange(any(), any(), null) } returns emptyList()
        coEvery { diaryRepo.getAllSymptomsOnce() } returns emptyList()
        coEvery { medicationRepo.getAllMedicationsUnfilteredOnce() } returns emptyList()

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.Self)

        assertTrue(result is Result.Success)
        coVerify { diaryRepo.getEntriesInRange("2026-06-01", "2026-06-10", null) }
    }

    @Test
    fun `ManagedDependent target uses local repositories with ID`() = runTest {
        val depId = "dep_456"
        coEvery { diaryRepo.getEntriesInRange(any(), any(), depId) } returns emptyList()
        coEvery { diaryRepo.getSymptomMarksInRange(any(), any(), depId) } returns emptyList()
        coEvery { medicationRepo.getMedicationTakenLogsInRange(any(), any(), depId) } returns emptyList()
        coEvery { diaryRepo.getDiarySymptomsInRange(any(), any(), depId) } returns emptyList()
        coEvery { medicationRepo.getMedicationEntriesInRange(any(), any(), depId) } returns emptyList()
        coEvery { diaryRepo.getAllSymptomsOnce() } returns emptyList()
        coEvery { medicationRepo.getAllMedicationsUnfilteredOnce() } returns emptyList()

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.ManagedDependent(depId))

        assertTrue(result is Result.Success)
        coVerify { diaryRepo.getEntriesInRange("2026-06-01", "2026-06-10", depId) }
    }

    @Test
    fun `LinkedChild target uses sync service data`() = runTest {
        val childUid = "child_789"
        val log = MedicationTakenLog(id = 1, medicationEntryId = 10, date = "2026-06-05")
        
        every { syncService.childrenMedicationTakenLogs } returns MutableStateFlow(mapOf(childUid to listOf(log)))
        coEvery { diaryRepo.getAllSymptomsOnce() } returns emptyList()

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.LinkedChild(childUid))

        assertTrue(result is Result.Success)
        val evidence = (result as Result.Success).data
        assertEquals(1, evidence.medicationLogs.size)
        assertEquals("2026-06-05", evidence.medicationLogs[0].date)
        
        coVerify(exactly = 0) { diaryRepo.getEntriesInRange(any(), any(), childUid) }
    }

    @Test
    fun `reports incomplete when sync is not available`() = runTest {
        every { syncService.isAvailable } returns MutableStateFlow(false)
        coEvery { diaryRepo.getAllSymptomsOnce() } returns emptyList()

        val result = repository.getEvidenceInRange("2026-06-01", "2026-06-10", PersonTarget.LinkedChild("child_1"))

        assertTrue(result is Result.Success)
        val evidence = (result as Result.Success).data
        assertEquals(false, evidence.isComplete)
    }
}
