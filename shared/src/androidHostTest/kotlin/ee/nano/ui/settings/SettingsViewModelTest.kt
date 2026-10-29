package ee.nano.ui.settings

import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.ChildLinkPreview
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.RoleChangeRequest
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.UserProfile
import ee.nano.sync.PairingStatus
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.settingsViewModel
import ee.nano.testsupport.selectedContextRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val profiles = FakeUserProfileRepository()
    private val context = selectedContextRepository(profiles)
    private val sync = FakeSyncRoles().apply {
        isAvailable.value = true
        currentUid.value = "parent"
    }

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = settingsViewModel(profiles = profiles, contextRepo = context, sync = sync)
        .also { dispatcher.scheduler.runCurrent() }

    private fun calls(name: String): List<List<Any?>> = sync.calls.filter { it.name == name }.map { it.args }

    private val kid = LinkedChild(uid = "kid", nickname = "Jüri", avatar = "🐻", colorIndex = 0)
    private val dependent = DependentPerson(id = "dep", nickname = "Vanaisa", avatar = "👴", colorIndex = 0)

    @Test
    fun `the first state is the sources' current one`() {
        profiles.save(UserProfile(nickname = "Mari", role = UserRole.PARENT))
        sync.linkedChildren.value = listOf(kid)
        sync.dependents.value = listOf(dependent)
        sync.lastError.value = "boom"
        sync.roleChangeRequests.value = listOf(RoleChangeRequest("kid", "Jüri", "🐻", 0L))
        sync.childrenSymptomMarks.value = mapOf("kid" to listOf(SymptomMark(id = 1L, date = "2026-10-01")), "other" to emptyList())

        val state = viewModel().uiState.value

        assertEquals("Mari", state.profile.nickname)
        assertTrue(state.isFirebaseAvailable)
        assertEquals("boom", state.lastError)
        assertEquals(listOf(kid), state.linkedChildren)
        assertEquals(listOf(dependent), state.dependents)
        assertEquals(1, state.roleChangeRequests.size)
        assertEquals("children with no record are left out", setOf("kid"), state.childrenWithData)
    }

    @Test
    fun `the state follows the sources while collected, and a refresh after the pipeline stopped is current`() = runTest(dispatcher) {
        val vm = viewModel()
        val collector = launch { vm.uiState.collect { } }
        runCurrent()
        sync.linkedChildren.value = listOf(kid)
        runCurrent()
        assertEquals(listOf(kid), vm.uiState.value.linkedChildren)

        collector.cancel()
        advanceTimeBy(5_001)
        runCurrent()
        sync.dependents.value = listOf(dependent)
        runCurrent()
        assertEquals("stopped: the shared state keeps the old value", emptyList<DependentPerson>(), vm.uiState.value.dependents)
        assertEquals(listOf(dependent), vm.refreshUiState().value.dependents)
    }

    @Test
    fun `a second dependent deletion while one runs is skipped and the row is marked pending`() {
        val remote = CompletableDeferred<Boolean>()
        sync.deleteDependentAnswer = { _, _ -> remote.await() }
        val vm = viewModel()

        vm.onEvent(SettingsEvent.DeleteDependent("dep"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(setOf("dep"), vm.deletingDependentIds.value)
        assertEquals(setOf("dep"), vm.refreshUiState().value.deletingDependentIds)
        vm.onEvent(SettingsEvent.DeleteDependent("dep"))
        dispatcher.scheduler.advanceUntilIdle()
        remote.complete(true)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf(listOf("parent", "dep")), calls("deleteDependent"))
        assertTrue(vm.deletingDependentIds.value.isEmpty())
    }

    @Test
    fun `a failed dependent deletion can be retried and keeps the dependent selected`() {
        sync.deleteDependentResult = false
        context.transformContext { it.copy(activePerson = PersonTarget.ManagedDependent("dep")) }
        val vm = viewModel()

        vm.onEvent(SettingsEvent.DeleteDependent("dep"))
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.deletingDependentIds.value.isEmpty())
        assertEquals(PersonTarget.ManagedDependent("dep"), context.selectedContext.value.activePerson)
        vm.onEvent(SettingsEvent.DeleteDependent("dep"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(List(2) { listOf("parent", "dep") }, calls("deleteDependent"))
    }

    @Test
    fun `a deleted active dependent leaves the shared context for Self, another person stays`() {
        context.transformContext { it.copy(activePerson = PersonTarget.ManagedDependent("dep")) }
        val vm = viewModel()
        vm.onEvent(SettingsEvent.DeleteDependent("dep"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(PersonTarget.Self, context.selectedContext.value.activePerson)

        context.transformContext { it.copy(activePerson = PersonTarget.LinkedChild("kid")) }
        vm.onEvent(SettingsEvent.DeleteDependent("other"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(PersonTarget.LinkedChild("kid"), context.selectedContext.value.activePerson)
    }

    @Test
    fun `unlinking the active child unlinks it and leaves the shared context for Self`() {
        context.transformContext { it.copy(activePerson = PersonTarget.LinkedChild("kid")) }
        val vm = viewModel()

        vm.onEvent(SettingsEvent.UnlinkChild("kid"))

        assertEquals(listOf(listOf("kid")), calls("unlinkChild"))
        assertEquals(PersonTarget.Self, context.selectedContext.value.activePerson)
    }

    @Test
    fun `unlinking a child who is not the active person keeps the person`() {
        context.transformContext { it.copy(activePerson = PersonTarget.ManagedDependent("dep")) }
        val vm = viewModel()

        vm.onEvent(SettingsEvent.UnlinkChild("kid"))

        assertEquals(PersonTarget.ManagedDependent("dep"), context.selectedContext.value.activePerson)
    }

    @Test
    fun `a dependent deletion that throws is logged, not a crash, and can be retried`() {
        sync.deleteDependentAnswer = { _, _ -> error("offline") }
        val vm = viewModel()

        vm.onEvent(SettingsEvent.DeleteDependent("dep"))
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(vm.deletingDependentIds.value.isEmpty())
        assertEquals(PersonTarget.Self, context.selectedContext.value.activePerson)
    }

    @Test
    fun `another account forgets the shown code`() {
        sync.pairingCode = "ABC123"
        val vm = viewModel()
        vm.onEvent(SettingsEvent.GeneratePairingCode)
        dispatcher.scheduler.runCurrent()

        sync.currentUid.value = "someone-else"
        dispatcher.scheduler.runCurrent()

        val state = vm.refreshUiState().value
        assertEquals(null, state.pairingCode)
        assertEquals(PairingStatus.IDLE, state.pairingStatus)
    }

    @Test
    fun `a collected state turns to success when a parent links, without a refresh`() = runTest(dispatcher) {
        sync.pairingCode = "ABC123"
        val vm = viewModel()
        val collector = launch { vm.uiState.collect { } }
        vm.onEvent(SettingsEvent.GeneratePairingCode)
        runCurrent()

        sync.linkedParentsList.value = listOf(LinkedParent("mum", "Ema", "🦉"))
        runCurrent()

        assertEquals(PairingStatus.SUCCESS, vm.uiState.value.pairingStatus)
        collector.cancel()
    }

    @Test
    fun `a generated code succeeds once a parent links, with Seaded off screen`() {
        sync.pairingCode = "ABC123"
        val vm = viewModel()

        vm.onEvent(SettingsEvent.GeneratePairingCode)
        dispatcher.scheduler.runCurrent()
        assertEquals(PairingStatus.GENERATED, vm.refreshUiState().value.pairingStatus)
        assertEquals("ABC123", vm.uiState.value.pairingCode)

        sync.linkedParentsList.value = listOf(LinkedParent("mum", "Ema", "🦉"))
        dispatcher.scheduler.runCurrent()
        assertEquals(PairingStatus.SUCCESS, vm.refreshUiState().value.pairingStatus)
    }

    @Test
    fun `request answers, the error dismissal and managed-person edits reach the sync roles`() {
        val vm = viewModel()

        vm.onEvent(SettingsEvent.ApproveRoleChange("a"))
        vm.onEvent(SettingsEvent.DenyRoleChange("b"))
        vm.onEvent(SettingsEvent.ApproveAccountDeletion("c"))
        vm.onEvent(SettingsEvent.DenyAccountDeletion("d"))
        vm.onEvent(SettingsEvent.CreateDependent("Vanaisa", "👴"))
        vm.onEvent(SettingsEvent.UpdateDependent("dep", "Vanaema", "👵"))
        sync.lastError.value = "boom"
        vm.onEvent(SettingsEvent.ClearLastError)

        assertEquals(listOf(listOf("a")), calls("approveRoleChange"))
        assertEquals(listOf(listOf("b")), calls("denyRoleChange"))
        assertEquals(listOf(listOf("c")), calls("approveAccountDeletion"))
        assertEquals(listOf(listOf("d")), calls("denyAccountDeletion"))
        assertEquals(listOf(listOf("parent", "Vanaisa", "👴")), calls("createDependent"))
        assertEquals(listOf(listOf("parent", "dep", "Vanaema", "👵")), calls("updateDependent"))
        assertEquals(null, sync.lastError.value)
    }

    @Test
    fun `a managed person is created and renamed with a trimmed name, never a blank one`() {
        val vm = viewModel()

        vm.onEvent(SettingsEvent.CreateDependent(" ", "👴"))
        vm.onEvent(SettingsEvent.UpdateDependent("dep", "\t", "👵"))
        vm.onEvent(SettingsEvent.CreateDependent("  Vanaisa ", "👴"))

        assertEquals(listOf(listOf("parent", "Vanaisa", "👴")), calls("createDependent"))
        assertTrue(calls("updateDependent").isEmpty())
    }

    @Test
    fun `without a signed-in parent no managed person is created, edited or deleted`() {
        sync.currentUid.value = null
        val vm = viewModel()

        vm.onEvent(SettingsEvent.CreateDependent("Vanaisa", "👴"))
        vm.onEvent(SettingsEvent.UpdateDependent("dep", "Vanaema", "👵"))
        vm.onEvent(SettingsEvent.DeleteDependent("dep"))
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(calls("createDependent").isEmpty() && calls("updateDependent").isEmpty() && calls("deleteDependent").isEmpty())
    }

    private val accountChanges = listOf(
        SettingsEvent.ApproveRoleChange("a") to "approveRoleChange",
        SettingsEvent.DenyRoleChange("b") to "denyRoleChange",
        SettingsEvent.ApproveAccountDeletion("c") to "approveAccountDeletion",
        SettingsEvent.DenyAccountDeletion("d") to "denyAccountDeletion",
        SettingsEvent.GeneratePairingCode to "generatePairingCode",
        SettingsEvent.UnlinkChild("kid") to "unlinkChild",
        SettingsEvent.CreateDependent("Vanaisa", "👴") to "createDependent",
        SettingsEvent.UpdateDependent("dep", "Vanaema", "👵") to "updateDependent",
        SettingsEvent.DeleteDependent("dep") to "deleteDependent",
    )

    @Test
    fun `the state follows a running account deletion`() {
        val vm = viewModel()
        assertFalse(vm.uiState.value.accountDeletionRunning)

        sync.accountDeletionRunning.value = true
        assertTrue(vm.refreshUiState().value.accountDeletionRunning)

        sync.accountDeletionRunning.value = false
        assertFalse(vm.refreshUiState().value.accountDeletionRunning)
    }

    @Test
    fun `while an account deletion runs every account change is ignored, and handled again after`() {
        sync.pairingCode = "ABC123"
        val vm = viewModel()
        sync.accountDeletionRunning.value = true

        accountChanges.forEach { (event, _) -> vm.onEvent(event) }
        dispatcher.scheduler.advanceUntilIdle()

        accountChanges.forEach { (_, call) -> assertTrue("$call while deleting", calls(call).isEmpty()) }
        assertTrue(vm.deletingDependentIds.value.isEmpty())

        sync.accountDeletionRunning.value = false
        accountChanges.forEach { (event, _) -> vm.onEvent(event) }
        dispatcher.scheduler.advanceUntilIdle()

        accountChanges.forEach { (_, call) -> assertEquals("$call after the deletion", 1, calls(call).size) }
    }

    @Test
    fun `while an account deletion runs the error dismissal still works`() {
        val vm = viewModel()
        sync.accountDeletionRunning.value = true
        sync.lastError.value = "boom"

        vm.onEvent(SettingsEvent.ClearLastError)

        assertNull(sync.lastError.value)
    }

    @Test
    fun `while an account deletion runs a child link answers null without a call, and calls through after`() = runTest(dispatcher) {
        sync.childLinkPreview = ChildLinkPreview(code = "ABCD1234", childUid = "kid", nickname = "Jüri", avatar = "🐻", isAlreadyLinked = false)
        sync.linkedChildResult = kid
        val vm = viewModel()
        sync.accountDeletionRunning.value = true

        assertNull(vm.childLinkCalls.preview("ABCD1234"))
        assertNull(vm.childLinkCalls.linkAndWait("ABCD1234", true))
        assertTrue(calls("previewChildByCode").isEmpty() && calls("linkChildByCode").isEmpty())

        sync.accountDeletionRunning.value = false

        assertEquals("kid", vm.childLinkCalls.preview("ABCD1234")?.childUid)
        assertEquals(listOf(listOf("ABCD1234")), calls("previewChildByCode"))
        assertEquals(kid, vm.childLinkCalls.linkAndWait("ABCD1234", true))
        assertEquals(listOf(listOf("ABCD1234", true)), calls("linkChildByCode"))
    }
}
