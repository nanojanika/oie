package ee.nano.sync

import ee.nano.data.local.UserProfileStore
import ee.nano.domain.model.DiaryEntryWithDetails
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
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_CHILD
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_DEPENDENT
import ee.nano.domain.repository.ISymptomCatalogRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import ee.nano.domain.enum.OieStation
import org.junit.Test
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.syncViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class SyncViewModelTest {

    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val medications = mockk<IMedicationRepository>()
    private val diaryEntries = mockk<IDiaryEntryRepository>()
    private val symptomCatalog = mockk<ISymptomCatalogRepository>()
    private val dayMarks = mockk<IDayMarkRepository>()
    private val pendingCleanups = mockk<IPendingCleanupRepository>()
    private val contextRepository = mockk<ISelectedContextRepository>(relaxed = true)
    private val syncService = mockk<SyncService>(relaxed = true)
    private val dispatcher = StandardTestDispatcher()
    private val childMarks = MutableStateFlow<Map<String, List<SymptomMark>>>(emptyMap())
    private val dependentMarks = MutableStateFlow<Map<String, List<SymptomMark>>>(emptyMap())
    private val currentUid = MutableStateFlow<String?>("parent")
    private val storedProfile = MutableStateFlow(UserProfile())
    private val linkedChildren = MutableStateFlow<List<LinkedChild>>(emptyList())

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        currentUid.value = "parent"
        childMarks.value = emptyMap()
        dependentMarks.value = emptyMap()
        storedProfile.value = UserProfile()
        every { profileStore.get() } answers { storedProfile.value }
        every { profileStore.profileFlow } returns storedProfile
        every { symptomCatalog.getAllSymptoms() } returns flowOf(emptyList())
        coEvery { pendingCleanups.getPendingRemoteCleanups() } returns emptyList()
        every { contextRepository.selectedContext } returns MutableStateFlow(SelectedAppContext())
        every { syncService.currentUid } returns currentUid
        every { syncService.childrenSymptomMarks } returns childMarks
        every { syncService.dependentSymptomMarks } returns dependentMarks
        every { syncService.isAvailable } returns MutableStateFlow(true)
        linkedChildren.value = emptyList()
        every { syncService.linkedChildren } returns linkedChildren
        every { syncService.linkedChildrenLoaded } returns MutableStateFlow(true)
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
    fun `the 37 pass-through flows are the roles' own state flows`() {
        val roles = FakeSyncRoles()
        val viewModel = syncViewModel(profileStore = profileStore, personCache = profileStore, contextRepo = contextRepository, sync = roles)

        val pairs = listOf(
            "isFirebaseAvailable" to (viewModel.isFirebaseAvailable to roles.isAvailable),
            "currentUid" to (viewModel.currentUid to roles.currentUid),
            "linkedChildren" to (viewModel.linkedChildren to roles.linkedChildren),
            "linkedChildrenLoaded" to (viewModel.linkedChildrenLoaded to roles.linkedChildrenLoaded),
            "childrenQuickMarks" to (viewModel.childrenQuickMarks to roles.childrenQuickMarks),
            "childrenDiaryEntries" to (viewModel.childrenDiaryEntries to roles.childrenDiaryEntries),
            "childrenDiaryDetails" to (viewModel.childrenDiaryDetails to roles.childrenDiaryDetails),
            "childrenSymptomMarks" to (viewModel.childrenSymptomMarks to roles.childrenSymptomMarks),
            "dependents" to (viewModel.dependents to roles.dependents),
            "linkedParentsSettled" to (viewModel.linkedParentsSettled to roles.linkedParentsSettled),
            "dependentsSettled" to (viewModel.dependentsSettled to roles.dependentsSettled),
            "settledListenerKeys" to (viewModel.settledListenerKeys to roles.settledListenerKeys),
            "dependentSymptomMarks" to (viewModel.dependentSymptomMarks to roles.dependentSymptomMarks),
            "dependentQuickMarks" to (viewModel.dependentQuickMarks to roles.dependentQuickMarks),
            "dependentDiaryDetails" to (viewModel.dependentDiaryDetails to roles.dependentDiaryDetails),
            "lastError" to (viewModel.lastError to roles.lastError),
            "writeRejected" to (viewModel.writeRejected to roles.writeRejected),
            "hasLinkedParents" to (viewModel.hasLinkedParents to roles.hasLinkedParents),
            "linkedParentsLoaded" to (viewModel.linkedParentsLoaded to roles.linkedParentsLoaded),
            "linkedParentsList" to (viewModel.linkedParentsList to roles.linkedParentsList),
            "remoteOwnSymptomMarks" to (viewModel.remoteOwnSymptomMarks to roles.remoteOwnSymptomMarks),
            "remoteOwnMedicationEntries" to (viewModel.remoteOwnMedicationEntries to roles.remoteOwnMedicationEntries),
            "remoteOwnMedicationRecords" to (viewModel.remoteOwnMedicationRecords to roles.remoteOwnMedicationRecords),
            "remoteOwnMedicationTakenLogs" to (viewModel.remoteOwnMedicationTakenLogs to roles.remoteOwnMedicationTakenLogs),
            "remoteOwnQuickMarks" to (viewModel.remoteOwnQuickMarks to roles.remoteOwnQuickMarks),
            "remoteOwnDiaryEntries" to (viewModel.remoteOwnDiaryEntries to roles.remoteOwnDiaryEntries),
            "remoteOwnDiaryDetails" to (viewModel.remoteOwnDiaryDetails to roles.remoteOwnDiaryDetails),
            "childrenMedicationEntries" to (viewModel.childrenMedicationEntries to roles.childrenMedicationEntries),
            "childrenMedicationRecords" to (viewModel.childrenMedicationRecords to roles.childrenMedicationRecords),
            "childrenMedicationTakenLogs" to (viewModel.childrenMedicationTakenLogs to roles.childrenMedicationTakenLogs),
            "roleChangeRequests" to (viewModel.roleChangeRequests to roles.roleChangeRequests),
            "accountDeletionRequests" to (viewModel.accountDeletionRequests to roles.accountDeletionRequests),
            "systemMessages" to (viewModel.systemMessages to roles.systemMessages),
            "roleChangePending" to (viewModel.roleChangePending to roles.roleChangePending),
            "dependentMedicationEntries" to (viewModel.dependentMedicationEntries to roles.dependentMedicationEntries),
            "dependentMedicationRecords" to (viewModel.dependentMedicationRecords to roles.dependentMedicationRecords),
            "dependentMedicationTakenLogs" to (viewModel.dependentMedicationTakenLogs to roles.dependentMedicationTakenLogs),
        )

        assertEquals(37, pairs.size)
        pairs.forEach { (name, flows) -> assertSame(name, flows.second, flows.first) }
    }

    @Test
    fun `a closed own account deletes and edits no remote own symptom mark`() {
        storedProfile.value = UserProfile(isInactive = true)
        every { syncService.remoteOwnSymptomMarks } returns MutableStateFlow(listOf(SymptomMark(id = 7L, date = TEST_DATE)))
        val viewModel = createViewModel()

        viewModel.deleteOwnRemoteSymptomMarkByDate(TEST_DATE)
        val edited = viewModel.onSymptomMarkToggled("own-uid", SymptomMark(id = 7L, date = TEST_DATE), null)

        assertFalse(edited)
        verify(exactly = 0) { syncService.deleteSymptomMarkRemote(any(), any()) }
        verify(exactly = 0) { syncService.uploadSymptomMark(any(), any()) }
    }

    @Test
    fun `every write for a closed linked child is dropped while other people still write`() {
        linkedChildren.value = listOf(
            LinkedChild(uid = "closed", nickname = "Jaan", avatar = "🦊", colorIndex = 0, isInactive = true),
            LinkedChild(uid = "open", nickname = "Mari", avatar = "🦊", colorIndex = 0)
        )
        childMarks.value = mapOf("closed" to listOf(SymptomMark(id = 7L, date = TEST_DATE)))
        val viewModel = createViewModel()
        val mark = SymptomMark(id = 8L, date = TEST_DATE)
        val quickMark = QuickMark(id = 3L, date = TEST_DATE, icon = "🤧")
        val entry = MedicationEntry(id = 4L, medicationId = 5L, startDate = TEST_DATE)
        val record = MedicationRecord(id = 5L, name = "Zyrtec")
        val log = MedicationTakenLog(id = 6L, medicationEntryId = 4L, date = TEST_DATE)

        viewModel.toggleChildSymptomMark("closed", TEST_DATE)
        viewModel.updateChildSymptomMark("closed", mark)
        viewModel.onSymptomMarkToggled("closed", mark, null)
        viewModel.uploadQuickMark(quickMark, "closed")
        viewModel.uploadQuickMarkCorrection(quickMark, "closed")
        viewModel.deleteQuickMarkRemote(3L, "closed")
        viewModel.uploadDiaryEntryFull(DiaryEntry(id = 1L, date = TEST_DATE), emptyList(), emptyList(), emptyList(), "closed")
        viewModel.deleteDiaryEntryRemote(1L, "closed")
        viewModel.uploadMedicationEntry(entry, "closed", record)
        viewModel.deleteMedicationEntryRemote(4L, "closed")
        viewModel.uploadMedicationRecord(record, "closed")
        viewModel.deleteMedicationRecordRemote(5L, "closed")
        viewModel.uploadMedicationTakenLog(log, "closed")
        viewModel.deleteMedicationTakenLogRemote(6L, "closed")

        verify(exactly = 0) { syncService.uploadSymptomMark(any(), any()) }
        verify(exactly = 0) { syncService.deleteSymptomMarkRemote(any(), any()) }
        verify(exactly = 0) { syncService.uploadQuickMark(any(), any(), any()) }
        verify(exactly = 0) { syncService.deleteQuickMarkRemote(any(), any()) }
        verify(exactly = 0) { syncService.uploadDiaryEntryFull(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { syncService.deleteDiaryEntryRemoteAwait(any(), any()) }
        verify(exactly = 0) { syncService.uploadMedicationEntry(any(), any(), any()) }
        verify(exactly = 0) { syncService.deleteMedicationEntryRemote(any(), any()) }
        verify(exactly = 0) { syncService.uploadMedicationRecord(any(), any()) }
        verify(exactly = 0) { syncService.deleteMedicationRecordRemote(any(), any()) }
        verify(exactly = 0) { syncService.uploadMedicationTakenLog(any(), any()) }
        verify(exactly = 0) { syncService.deleteMedicationTakenLogRemote(any(), any()) }

        viewModel.uploadQuickMark(quickMark, "open")
        viewModel.uploadMedicationTakenLog(log, "open")
        viewModel.uploadQuickMark(quickMark, null)

        verify { syncService.uploadQuickMark("open", quickMark, false) }
        verify { syncService.uploadMedicationTakenLog("open", log) }
        verify { syncService.uploadQuickMark("parent", quickMark, false) }
        verify(atLeast = 1) { syncService.reportWriteRejected() }
    }

    @Test
    fun `a known child the list does not confirm is not written, a dependent still is`() {
        every { profileStore.getPersonType("kid") } returns TYPE_CHILD
        every { profileStore.getPersonType("dep") } returns TYPE_DEPENDENT
        val quickMark = QuickMark(id = 3L, date = TEST_DATE, icon = "🤧")
        val viewModel = createViewModel()

        viewModel.uploadQuickMark(quickMark, "kid")
        viewModel.uploadQuickMark(quickMark, "dep")

        verify(exactly = 0) { syncService.uploadQuickMark("kid", any(), any()) }
        verify(exactly = 1) { syncService.reportWriteRejected() }
        verify { syncService.uploadQuickMark("dep", quickMark, false) }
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
    fun `listener-driven inactive flags reach the profile live`() {
        val viewModel = createViewModel()
        dispatcher.scheduler.advanceUntilIdle()
        assertFalse(viewModel.profile.value.isInactive)

        storedProfile.value = UserProfile(isInactive = true, pendingDeletion = true)
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.profile.value.isInactive)
        assertTrue(viewModel.profile.value.pendingDeletion)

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
    fun `an edit after setup keeps the stored role and the first setup takes the chosen one`() {
        storedProfile.value = UserProfile(nickname = "Mari", role = UserProfile.ROLE_PARENT)
        every { profileStore.isSetupComplete() } returns true
        val viewModel = createViewModel()

        viewModel.saveProfile(UserProfile(nickname = "Mari-Liis", role = UserProfile.ROLE_CHILD))
        verify { profileStore.save(UserProfile(nickname = "Mari-Liis", role = UserProfile.ROLE_PARENT)) }

        storedProfile.value = UserProfile()
        every { profileStore.isSetupComplete() } returns false
        viewModel.saveProfile(UserProfile(nickname = "Ema", role = UserProfile.ROLE_PARENT))
        verify { profileStore.save(UserProfile(nickname = "Ema", role = UserProfile.ROLE_PARENT)) }
    }

    @Test
    fun `a failed account deletion returns false only once it failed and restores everything it reset`() {
        storedProfile.value = UserProfile(nickname = "Mari")
        val original = SelectedAppContext(activePerson = PersonTarget.ManagedDependent("dependent"), useCustomRange = true)
        val context = MutableStateFlow(original)
        every { contextRepository.selectedContext } returns context
        every { contextRepository.updateContext(any()) } answers { context.value = firstArg() }
        val remote = CompletableDeferred<Boolean>()
        coEvery { syncService.deleteAccount() } coAnswers { remote.await() }
        val viewModel = createViewModel()
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.toggleChildSelection("kid")
        viewModel.toggleDependentSelection("dependent")
        viewModel.toggleOwnData()
        viewModel.setSharedDateRange("2026-08-01", "2026-08-31")
        viewModel.toggleMonitoredSymptom(5L)
        privateFlow<Set<String>>(viewModel, "_forecastTrendMarkedDates").value = setOf("2026-08-02")
        privateFlow<Map<String, List<String>>>(viewModel, "_forecastMarkIconsByDate").value = mapOf("2026-08-02" to listOf("🤧"))
        val before = listOf(
            viewModel.selectedChildUids.value, viewModel.selectedDependentIds.value, viewModel.showOwnData.value,
            viewModel.sharedStartDate.value, viewModel.sharedEndDate.value, viewModel.monitoredSymptomIds.value,
            viewModel.forecastTrendMarkedDates.value, viewModel.forecastMarkIconsByDate.value
        )
        assertEquals(setOf(5L), viewModel.monitoredSymptomIds.value)
        val beforeContext = context.value

        var result: Boolean? = null
        TestScope(dispatcher).launch { result = viewModel.deleteAccount() }
        dispatcher.scheduler.advanceUntilIdle()
        assertNull(result)
        assertEquals("Mari", viewModel.profile.value.nickname)
        assertEquals(PersonTarget.Self, context.value.activePerson)
        assertTrue(viewModel.monitoredSymptomIds.value.isEmpty())
        assertTrue(viewModel.forecastTrendMarkedDates.value.isEmpty())
        assertTrue(viewModel.accountDeletionInProgress.value)

        remote.complete(false)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(false, result)
        assertEquals("Mari", viewModel.profile.value.nickname)
        assertEquals(
            before,
            listOf(
                viewModel.selectedChildUids.value, viewModel.selectedDependentIds.value, viewModel.showOwnData.value,
                viewModel.sharedStartDate.value, viewModel.sharedEndDate.value, viewModel.monitoredSymptomIds.value,
                viewModel.forecastTrendMarkedDates.value, viewModel.forecastMarkIconsByDate.value
            )
        )
        assertEquals(beforeContext, context.value)
        assertFalse(viewModel.accountDeletionInProgress.value)
    }

    @Test
    fun `a successful account deletion returns true`() {
        storedProfile.value = UserProfile(nickname = "Mari")
        coEvery { syncService.deleteAccount() } coAnswers { storedProfile.value = UserProfile(); true }
        val viewModel = createViewModel()

        var result: Boolean? = null
        TestScope(dispatcher).launch { result = viewModel.deleteAccount() }
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(true, result)
        assertEquals(UserProfile(), viewModel.profile.value)
        assertFalse(viewModel.accountDeletionInProgress.value)
    }

    @Test
    fun `a second account deletion while one runs is refused and deletes once`() {
        val remote = CompletableDeferred<Boolean>()
        coEvery { syncService.deleteAccount() } coAnswers { remote.await() }
        val viewModel = createViewModel()
        val scope = TestScope(dispatcher)

        val results = mutableListOf<Boolean>()
        scope.launch { results += viewModel.deleteAccount() }
        dispatcher.scheduler.advanceUntilIdle()
        scope.launch { results += viewModel.deleteAccount() }
        dispatcher.scheduler.advanceUntilIdle()
        remote.complete(true)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf(false, true), results)
        coVerify(exactly = 1) { syncService.deleteAccount() }
    }

    @Test
    fun `a second dependent deletion while one runs is skipped and the row is marked pending`() {
        val remote = CompletableDeferred<Boolean>()
        coEvery { syncService.deleteDependent(any(), any()) } coAnswers { remote.await() }
        val viewModel = createViewModel()

        viewModel.deleteDependent("dependent")
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(setOf("dependent"), viewModel.deletingDependentIds.value)
        viewModel.deleteDependent("dependent")
        dispatcher.scheduler.advanceUntilIdle()
        remote.complete(true)
        dispatcher.scheduler.advanceUntilIdle()

        coVerify(exactly = 1) { syncService.deleteDependent("parent", "dependent") }
        assertTrue(viewModel.deletingDependentIds.value.isEmpty())
    }

    @Test
    fun `a failed dependent deletion can be retried`() {
        coEvery { syncService.deleteDependent(any(), any()) } returns false
        val viewModel = createViewModel()

        viewModel.deleteDependent("dependent")
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(viewModel.deletingDependentIds.value.isEmpty())
        viewModel.deleteDependent("dependent")
        dispatcher.scheduler.advanceUntilIdle()

        coVerify(exactly = 2) { syncService.deleteDependent("parent", "dependent") }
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

    private fun stubCleanupQueue(pending: List<PendingRemoteCleanup>) {
        val rows = pending.toMutableList()
        coEvery { pendingCleanups.getPendingRemoteCleanups() } answers { rows.toList() }
        coEvery { pendingCleanups.deletePendingRemoteCleanup(any()) } answers { rows.removeAll { it.id == firstArg<Long>() }; Unit }
    }

    @Test
    fun `a collapsed diary entry's document is deleted and its survivor uploaded, once`() {
        val survivor = DiaryEntry(id = 1, date = TEST_DATE, notes = "a\nb")
        stubCleanupQueue(listOf(PendingRemoteCleanup(id = 1, kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 2, survivorId = 1)))
        coEvery { diaryEntries.getEntryById(1) } returns survivor
        coEvery { diaryEntries.getDiarySymptomsForEntry(1) } returns listOf(DiarySymptom(1, 5, 3))
        coEvery { diaryEntries.getAllergensForEntryOnce(1) } returns emptyList()
        val record = SymptomRecord(id = 5, nameEt = "Nohu", icon = "🤒")
        coEvery { symptomCatalog.getAllSymptomsOnce() } returns listOf(record, SymptomRecord(id = 6, nameEt = "Köha", icon = "🗣"))

        val viewModel = createViewModel()
        dispatcher.scheduler.runCurrent()
        viewModel.flushPendingRemoteCleanups()
        dispatcher.scheduler.runCurrent()

        coVerify(exactly = 1) { syncService.uploadDiaryEntryFullAwait("parent", survivor, listOf(DiarySymptom(1, 5, 3)), emptyList(), listOf(record)) }
        coVerify(exactly = 1) { syncService.deleteDiaryEntryRemoteAwait("parent", 2) }
        coVerify(exactly = 1) { pendingCleanups.deletePendingRemoteCleanup(1) }
    }

    @Test
    fun `a cleanup for a child this device cannot write for yet stays queued`() {
        stubCleanupQueue(listOf(PendingRemoteCleanup(id = 1, kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 2, survivorId = 1, targetUid = "child")))
        linkedChildren.value = listOf(LinkedChild(uid = "child", nickname = "Mari", avatar = "🦊", colorIndex = 0, isInactive = true))

        createViewModel()
        dispatcher.scheduler.runCurrent()

        coVerify(exactly = 0) { syncService.deleteDiaryEntryRemoteAwait(any(), any()) }
        coVerify(exactly = 0) { pendingCleanups.deletePendingRemoteCleanup(any()) }

        linkedChildren.value = listOf(LinkedChild(uid = "child", nickname = "Mari", avatar = "🦊", colorIndex = 0, isInactive = false))
        coEvery { diaryEntries.getEntryById(1) } returns null
        dispatcher.scheduler.runCurrent()

        coVerify(exactly = 1) { syncService.deleteDiaryEntryRemoteAwait("child", 2) }
        coVerify(exactly = 1) { pendingCleanups.deletePendingRemoteCleanup(1) }
    }

    @Test
    fun `the one-time reconcile folds same-date remote self marks into the local one`() {
        stubCleanupQueue(listOf(PendingRemoteCleanup(id = 3, kind = PendingRemoteCleanup.KIND_RECONCILE_SELF_MARKS, loserId = 0, survivorId = 0)))
        val local = SymptomMark(id = 1, date = TEST_DATE, notes = "hommik")
        coEvery { dayMarks.getAllSelfSymptomMarks() } returns listOf(local)
        coEvery { dayMarks.getSymptomMarkById(1) } returns local
        coEvery { dayMarks.updateSymptomMark(any()) } returns Unit
        coEvery { syncService.fetchSymptomMarks("parent") } returns listOf(local, SymptomMark(id = 9, date = TEST_DATE, notes = "õhtu"))

        createViewModel()
        dispatcher.scheduler.runCurrent()

        val merged = local.copy(notes = "hommik\nõhtu")
        coVerify(exactly = 1) { dayMarks.updateSymptomMark(merged) }
        coVerify(exactly = 1) { syncService.uploadSymptomMarkAwait("parent", merged) }
        coVerify(exactly = 1) { syncService.deleteSymptomMarkRemoteAwait("parent", 9) }
        coVerify(exactly = 1) { pendingCleanups.deletePendingRemoteCleanup(3) }
    }

    @Test
    fun `a rejected remote write keeps the cleanup queued`() {
        stubCleanupQueue(listOf(PendingRemoteCleanup(id = 1, kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 2, survivorId = 1)))
        coEvery { diaryEntries.getEntryById(1) } returns null
        coEvery { syncService.deleteDiaryEntryRemoteAwait("parent", 2) } throws IllegalStateException("PERMISSION_DENIED")

        createViewModel()
        dispatcher.scheduler.advanceUntilIdle()

        coVerify(exactly = 0) { pendingCleanups.deletePendingRemoteCleanup(any()) }
    }

    @Test
    fun `the reconcile leaves a mark the user removed meanwhile alone`() {
        stubCleanupQueue(listOf(PendingRemoteCleanup(id = 3, kind = PendingRemoteCleanup.KIND_RECONCILE_SELF_MARKS, loserId = 0, survivorId = 0)))
        coEvery { dayMarks.getAllSelfSymptomMarks() } returns listOf(SymptomMark(id = 1, date = TEST_DATE))
        coEvery { dayMarks.getSymptomMarkById(1) } returns null
        coEvery { syncService.fetchSymptomMarks("parent") } returns listOf(SymptomMark(id = 9, date = TEST_DATE, notes = "õhtu"))

        createViewModel()
        dispatcher.scheduler.advanceUntilIdle()

        coVerify(exactly = 0) { dayMarks.updateSymptomMark(any()) }
        coVerify(exactly = 0) { syncService.uploadSymptomMarkAwait(any(), any()) }
    }

    @Test
    fun `a failed reconcile read keeps the job for the next sync`() {
        stubCleanupQueue(listOf(PendingRemoteCleanup(id = 3, kind = PendingRemoteCleanup.KIND_RECONCILE_SELF_MARKS, loserId = 0, survivorId = 0)))
        coEvery { dayMarks.getAllSelfSymptomMarks() } returns emptyList()
        coEvery { syncService.fetchSymptomMarks(any()) } throws IllegalStateException("offline")

        createViewModel()
        dispatcher.scheduler.runCurrent()

        coVerify(exactly = 0) { pendingCleanups.deletePendingRemoteCleanup(any()) }
    }

    @Test
    fun `clearing the view model leaves the shared sync service running`() {
        val viewModel = createViewModel()

        androidx.lifecycle.ViewModel::class.java.getDeclaredMethod("onCleared")
            .apply { isAccessible = true }
            .invoke(viewModel)

        verify(exactly = 0) { syncService.dispose() }
    }

    @Test
    fun `a null or blank start or end clears the forecast overlays`() {
        every { contextRepository.selectedContext } returns MutableStateFlow(SelectedAppContext(activePerson = PersonTarget.LinkedChild("child")))
        childMarks.value = mapOf("child" to listOf(SymptomMark(id = 1L, date = "2026-05-02")))
        val vm = createViewModel()
        dispatcher.scheduler.advanceUntilIdle()

        for ((start, end) in listOf(null to "2026-05-31", "2026-05-01" to null, " " to "2026-05-31", "2026-05-01" to "")) {
            vm.loadForecastMarkOverlays("2026-05-01", "2026-05-31")
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(setOf("2026-05-02"), vm.forecastTrendMarkedDates.value)

            vm.loadForecastMarkOverlays(start, end)

            assertTrue("$start..$end must clear the overlays at once", vm.forecastTrendMarkedDates.value.isEmpty())
            assertTrue(vm.forecastMarkIconsByDate.value.isEmpty())
            assertTrue(vm.forecastSymptomsByDate.value.isEmpty())
            assertTrue(vm.forecastMedicationPeriods.value.isEmpty())
        }
    }

    private fun createViewModel() = syncViewModel(profileStore = profileStore, personCache = profileStore, medications = medications, diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, pendingCleanups = pendingCleanups, contextRepo = contextRepository, sync = syncService)

    @Suppress("UNCHECKED_CAST")
    private fun <T> privateFlow(target: Any, name: String): MutableStateFlow<T> =
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(target) as MutableStateFlow<T>

    private companion object {
        const val TEST_DATE = "2026-08-20"
    }
}
