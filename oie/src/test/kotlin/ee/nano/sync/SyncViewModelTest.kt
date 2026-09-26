package ee.nano.sync

import ee.nano.data.local.DiaryDao
import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.DiaryEntryWithDetails
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.ISelectedContextRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import ee.nano.domain.enum.OieStation
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncViewModelTest {

    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val dao = mockk<DiaryDao>()
    private val contextRepository = mockk<ISelectedContextRepository>(relaxed = true)
    private val syncService = mockk<SyncService>(relaxed = true)
    private val dispatcher = StandardTestDispatcher()
    private val childMarks = MutableStateFlow<Map<String, List<SymptomMark>>>(emptyMap())
    private val dependentMarks = MutableStateFlow<Map<String, List<SymptomMark>>>(emptyMap())
    private val currentUid = MutableStateFlow<String?>("parent")
    private val storedProfile = MutableStateFlow(UserProfile())

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        currentUid.value = "parent"
        childMarks.value = emptyMap()
        dependentMarks.value = emptyMap()
        storedProfile.value = UserProfile()
        every { profileStore.get() } answers { storedProfile.value }
        every { profileStore.profileFlow } returns storedProfile
        every { dao.getAllSymptoms() } returns flowOf(emptyList())
        every { contextRepository.selectedContext } returns MutableStateFlow(SelectedAppContext())
        every { syncService.currentUid } returns currentUid
        every { syncService.childrenSymptomMarks } returns childMarks
        every { syncService.dependentSymptomMarks } returns dependentMarks
        every { syncService.isAvailable } returns MutableStateFlow(true)
        every { syncService.isGuestSession } returns MutableStateFlow(false)
        every { syncService.remoteProfile } returns MutableStateFlow(null)
        every { syncService.linkedChildren } returns MutableStateFlow(emptyList())
        every { syncService.childrenQuickMarks } returns MutableStateFlow(emptyMap())
        every { syncService.childrenDiaryEntries } returns MutableStateFlow(emptyMap())
        every { syncService.childrenDiaryDetails } returns MutableStateFlow<Map<String, List<DiaryEntryWithDetails>>>(emptyMap())
        every { syncService.dependents } returns MutableStateFlow(emptyList())
        every { syncService.lastError } returns MutableStateFlow(null)
        every { syncService.hasLinkedParents } returns MutableStateFlow(false)
        every { syncService.linkedParentsList } returns MutableStateFlow(emptyList())
        every { syncService.remoteOwnSymptomMarks } returns MutableStateFlow(emptyList())
        every { syncService.remoteOwnMedicationEntries } returns MutableStateFlow(emptyList())
        every { syncService.remoteOwnMedicationRecords } returns MutableStateFlow(emptyList())
        every { syncService.remoteOwnMedicationTakenLogs } returns MutableStateFlow(emptyList())
        every { syncService.remoteOwnQuickMarks } returns MutableStateFlow(emptyList())
        every { syncService.remoteOwnDiaryEntries } returns MutableStateFlow(emptyList())
        every { syncService.remoteOwnDiaryDetails } returns MutableStateFlow(emptyList())
        every { syncService.childrenMedicationEntries } returns MutableStateFlow(emptyMap())
        every { syncService.childrenMedicationRecords } returns MutableStateFlow(emptyMap())
        every { syncService.childrenMedicationTakenLogs } returns MutableStateFlow(emptyMap())
        every { syncService.roleChangeRequests } returns MutableStateFlow(emptyList())
        every { syncService.accountDeletionRequests } returns MutableStateFlow(emptyList())
        every { syncService.systemMessages } returns MutableStateFlow(emptyList())
        every { syncService.roleChangePending } returns MutableStateFlow(false)
        every { syncService.dependentMedicationEntries } returns MutableStateFlow(emptyMap())
        every { syncService.dependentMedicationRecords } returns MutableStateFlow(emptyMap())
        every { syncService.dependentMedicationTakenLogs } returns MutableStateFlow(emptyMap())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `linked child toggle deletes existing mark through child route`() {
        childMarks.value = mapOf("child" to listOf(SymptomMark(id = 7L, date = TEST_DATE)))

        createViewModel().toggleChildSymptomMark("child", TEST_DATE)

        verify { syncService.deleteSymptomMarkRemote("child", 7L) }
        verify(exactly = 0) { syncService.uploadSymptomMark(any(), any()) }
        verify(exactly = 0) { syncService.deleteDependentSymptomMark(any(), any(), any()) }
        verify(exactly = 0) { syncService.uploadDependentSymptomMark(any(), any(), any()) }
    }

    @Test
    fun `linked child toggle creates dated mark through child route`() {
        createViewModel().toggleChildSymptomMark("child", TEST_DATE)

        verify {
            syncService.uploadSymptomMark(
                "child",
                match { it.id > 0L && it.date == TEST_DATE && it.createdAt > 0L }
            )
        }
        verify(exactly = 0) { syncService.deleteSymptomMarkRemote(any(), any()) }
        verify(exactly = 0) { syncService.deleteDependentSymptomMark(any(), any(), any()) }
        verify(exactly = 0) { syncService.uploadDependentSymptomMark(any(), any(), any()) }
    }

    @Test
    fun `dependent toggle deletes existing mark through dependent route`() {
        dependentMarks.value = mapOf("dependent" to listOf(SymptomMark(id = 9L, date = TEST_DATE)))

        createViewModel().toggleDependentSymptomMark("dependent", TEST_DATE)

        verify { syncService.deleteDependentSymptomMark("parent", "dependent", 9L) }
        verify(exactly = 0) { syncService.uploadDependentSymptomMark(any(), any(), any()) }
        verify(exactly = 0) { syncService.deleteSymptomMarkRemote(any(), any()) }
        verify(exactly = 0) { syncService.uploadSymptomMark(any(), any()) }
    }

    @Test
    fun `dependent toggle creates dated mark through dependent route`() {
        createViewModel().toggleDependentSymptomMark("dependent", TEST_DATE)

        verify {
            syncService.uploadDependentSymptomMark(
                "parent",
                "dependent",
                match { it.id > 0L && it.date == TEST_DATE && it.createdAt > 0L }
            )
        }
        verify(exactly = 0) { syncService.deleteDependentSymptomMark(any(), any(), any()) }
        verify(exactly = 0) { syncService.deleteSymptomMarkRemote(any(), any()) }
        verify(exactly = 0) { syncService.uploadSymptomMark(any(), any()) }
    }

    @Test
    fun `inactive profile blocks linked-person toggles`() {
        storedProfile.value = UserProfile(isInactive = true)
        childMarks.value = mapOf("child" to listOf(SymptomMark(id = 7L, date = TEST_DATE)))
        dependentMarks.value = mapOf("dependent" to listOf(SymptomMark(id = 9L, date = TEST_DATE)))
        val viewModel = createViewModel()

        viewModel.toggleChildSymptomMark("child", TEST_DATE)
        viewModel.toggleDependentSymptomMark("dependent", TEST_DATE)

        verify(exactly = 0) { syncService.uploadSymptomMark(any(), any()) }
        verify(exactly = 0) { syncService.uploadDependentSymptomMark(any(), any(), any()) }
        verify(exactly = 0) { syncService.deleteSymptomMarkRemote(any(), any()) }
        verify(exactly = 0) { syncService.deleteDependentSymptomMark(any(), any(), any()) }
    }

    @Test
    fun `missing parent uid blocks dependent toggle`() {
        currentUid.value = null

        createViewModel().toggleDependentSymptomMark("dependent", TEST_DATE)

        verify(exactly = 0) { syncService.uploadDependentSymptomMark(any(), any(), any()) }
        verify(exactly = 0) { syncService.deleteDependentSymptomMark(any(), any(), any()) }
    }

    @Test
    fun `a child day mark takes the parent's preselected station`() {
        every { contextRepository.selectedContext } returns
            MutableStateFlow(SelectedAppContext(station = OieStation.TARTU))

        createViewModel().toggleChildSymptomMark("child", TEST_DATE)

        verify {
            syncService.uploadSymptomMark(
                "child",
                match { it.stationId == OieStation.TARTU.id }
            )
        }
    }

    @Test
    fun `a dependent day mark takes the parent's preselected station`() {
        every { contextRepository.selectedContext } returns
            MutableStateFlow(SelectedAppContext(station = OieStation.JOHVI))

        createViewModel().toggleDependentSymptomMark("dependent", TEST_DATE)

        verify {
            syncService.uploadDependentSymptomMark(
                "parent",
                "dependent",
                match { it.stationId == OieStation.JOHVI.id }
            )
        }
    }

    @Test
    fun `listener-driven inactive flags reach profile and activeProfile live`() {
        val viewModel = createViewModel()
        dispatcher.scheduler.advanceUntilIdle()
        assertFalse(viewModel.profile.value.isInactive)

        storedProfile.value = UserProfile(isInactive = true, pendingDeletion = true)
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.profile.value.isInactive)
        assertTrue(viewModel.profile.value.pendingDeletion)
        assertTrue(viewModel.activeProfile.value.isInactive)
        assertTrue(viewModel.activeProfile.value.pendingDeletion)

        viewModel.toggleChildSymptomMark("child", TEST_DATE)
        verify(exactly = 0) { syncService.uploadSymptomMark(any(), any()) }
    }

    @Test
    fun `saving an edited profile keeps the stored deletion flags`() {
        storedProfile.value = UserProfile(nickname = "Mari", isInactive = true, pendingDeletion = true)
        val viewModel = createViewModel()

        viewModel.saveProfile(UserProfile(nickname = "Mari-Liis"))

        verify {
            profileStore.save(UserProfile(nickname = "Mari-Liis", isInactive = true, pendingDeletion = true))
        }
    }

    @Test
    fun `a failed account deletion restores the blanked profile`() {
        storedProfile.value = UserProfile(nickname = "Mari")
        coEvery { syncService.deleteAccount() } returns false
        val viewModel = createViewModel()
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.deleteAccount())
        assertEquals("", viewModel.profile.value.nickname)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("Mari", viewModel.profile.value.nickname)
    }

    @Test
    fun `a failed dependent deletion keeps the dependent selected`() {
        coEvery { syncService.deleteDependent(any(), any()) } returns false
        val viewModel = createViewModel()
        viewModel.setActivePerson(PersonTarget.ManagedDependent("dependent"))

        viewModel.deleteDependent("dependent")
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(setOf("dependent"), viewModel.selectedDependentIds.value)
    }

    @Test
    fun `a successful dependent deletion clears the selection`() {
        coEvery { syncService.deleteDependent(any(), any()) } returns true
        val viewModel = createViewModel()
        viewModel.setActivePerson(PersonTarget.ManagedDependent("dependent"))

        viewModel.deleteDependent("dependent")
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.selectedDependentIds.value.isEmpty())
    }

    private fun createViewModel() = SyncViewModel(profileStore, dao, contextRepository, syncService)

    private companion object {
        const val TEST_DATE = "2026-08-20"
    }
}
