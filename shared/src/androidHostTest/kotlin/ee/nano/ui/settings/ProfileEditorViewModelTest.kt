package ee.nano.ui.settings

import ee.nano.domain.enum.UserRole
import ee.nano.domain.sync.RelationCommandErrors
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.Nickname
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.sync.MARK_COLLECTIONS
import ee.nano.sync.OwnDataState
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.profileEditorViewModel
import ee.nano.testsupport.selectedContextRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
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
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileEditorViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val profiles = FakeUserProfileRepository()
    private val context = selectedContextRepository(profiles)
    private val sync = FakeSyncRoles()

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(profiles: IUserProfileRepository = this.profiles) =
        profileEditorViewModel(profiles = profiles, contextRepo = context, sync = sync).also { dispatcher.scheduler.runCurrent() }

    private fun calls(name: String): List<List<Any?>> = sync.calls.filter { it.name == name }.map { it.args }

    private fun ownDataLoaded() {
        sync.currentUid.value = "kid"
        sync.linkedParentsSettled.value = true
        sync.linkedParentsLoaded.value = true
        sync.hasLinkedParents.value = true
        sync.settledListenerKeys.value = MARK_COLLECTIONS.map { "self:$it" }.toSet()
    }

    @Test
    fun `the first state is the sources' current one`() {
        profiles.save(UserProfile(nickname = "Mari", role = UserRole.CHILD))
        sync.roleChangePending.value = true
        sync.currentUid.value = "kid"
        sync.linkedParentsSettled.value = true
        sync.linkedParentsLoaded.value = true
        sync.hasLinkedParents.value = true
        sync.remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 1L, date = "2026-10-01"))

        val state = viewModel().uiState.value

        assertEquals("Mari", state.profile.nickname)
        assertTrue(state.roleChangePending)
        assertTrue(state.hasLinkedParents)
        assertTrue(state.linkedParentsLoaded)
        assertTrue(state.hasOwnRemoteData)
        assertEquals("the own collections have not delivered yet", OwnDataState.LOADING, state.ownDataState)
        assertFalse(state.accountDeletionInProgress)
    }

    @Test
    fun `the own-data state turns ready once the own collections deliver, and failed when one fails`() {
        sync.currentUid.value = "kid"
        sync.linkedParentsSettled.value = true
        sync.linkedParentsLoaded.value = true
        sync.hasLinkedParents.value = true
        val vm = viewModel()
        assertEquals(OwnDataState.LOADING, vm.uiState.value.ownDataState)

        ownDataLoaded()
        assertEquals(OwnDataState.READY, vm.refreshUiState().value.ownDataState)

        sync.failedListenerKeys.value = setOf("self:${MARK_COLLECTIONS.first()}")
        assertEquals(OwnDataState.FAILED, vm.refreshUiState().value.ownDataState)
    }

    @Test
    fun `the state follows the sources while collected, and a refresh after the pipeline stopped is current`() = runTest(dispatcher) {
        val vm = viewModel()
        val collector = launch { vm.uiState.collect { } }
        runCurrent()
        sync.roleChangePending.value = true
        runCurrent()
        assertTrue(vm.uiState.value.roleChangePending)

        collector.cancel()
        advanceTimeBy(5_001.milliseconds)
        runCurrent()
        sync.hasLinkedParents.value = true
        runCurrent()
        assertFalse("stopped: the shared state keeps the old value", vm.uiState.value.hasLinkedParents)
        assertTrue(vm.refreshUiState().value.hasLinkedParents)
    }

    @Test
    fun `a failed request shows in the editor until dismissed, a Seaded-only error does not`() {
        val vm = viewModel()

        sync.lastError.value = RelationCommandErrors.REQUEST_FAILED
        assertEquals(RelationCommandErrors.REQUEST_FAILED, vm.refreshUiState().value.requestError)
        vm.onEvent(ProfileEditorEvent.DismissRequestError)
        assertEquals(null, vm.refreshUiState().value.requestError)

        sync.lastError.value = RelationCommandErrors.DECISION_FAILED
        assertEquals(null, vm.refreshUiState().value.requestError)
    }

    @Test
    fun `the requests and the reload reach the sync roles`() {
        val vm = viewModel()

        vm.onEvent(ProfileEditorEvent.RequestRoleChange)
        vm.onEvent(ProfileEditorEvent.RequestAccountDeletion)
        vm.onEvent(ProfileEditorEvent.ReloadOwnData)

        assertEquals(listOf("requestRoleChange", "requestAccountDeletion", "reloadOwnData"), sync.calls.map { it.name })
    }

    @Test
    fun `saving an edited profile keeps the stored deletion flags and uploads it`() {
        profiles.save(UserProfile(nickname = "Mari", isInactive = true, pendingDeletion = true))
        val vm = viewModel()

        vm.onEvent(ProfileEditorEvent.Save(UserProfile(nickname = "Mari-Liis")))

        assertEquals(UserProfile(nickname = "Mari-Liis", isInactive = true, pendingDeletion = true), profiles.get())
        assertEquals(1, calls("uploadCurrentProfile").size)
    }

    @Test
    fun `the first setup of a signed-in guest keeps the stored account id, so own records still carry the own name`() {
        profiles.save(UserProfile(firebaseUid = "uid-guest"))
        val vm = viewModel()

        vm.onEvent(ProfileEditorEvent.Save(UserProfile(nickname = "Ema", role = UserRole.PARENT)))

        assertEquals("uid-guest", profiles.get().firebaseUid)
        assertEquals("Ema", profiles.get().nickname)
    }

    @Test
    fun `a saved name is trimmed and capped, and a blank one is not saved or uploaded`() {
        profiles.save(UserProfile(nickname = "Mari"))
        val vm = viewModel()

        vm.onEvent(ProfileEditorEvent.Save(UserProfile(nickname = "   ")))
        assertEquals("Mari", profiles.get().nickname)
        assertTrue(calls("uploadCurrentProfile").isEmpty())

        vm.onEvent(ProfileEditorEvent.Save(UserProfile(nickname = "  " + "a".repeat(40))))
        assertEquals("a".repeat(Nickname.MAX_LENGTH), profiles.get().nickname)
        assertEquals(1, calls("uploadCurrentProfile").size)
    }

    @Test
    fun `an edit after setup keeps the stored role and the first setup takes the chosen one`() {
        profiles.save(UserProfile(nickname = "Mari", role = UserRole.PARENT))
        viewModel().onEvent(ProfileEditorEvent.Save(UserProfile(nickname = "Mari-Liis", role = UserRole.CHILD)))
        assertEquals(UserRole.PARENT, profiles.get().role)

        val firstSetup = object : IUserProfileRepository by profiles {
            override fun isSetupComplete(): Boolean = false
        }
        profiles.save(UserProfile())
        viewModel(firstSetup).onEvent(ProfileEditorEvent.Save(UserProfile(nickname = "Ema", role = UserRole.PARENT)))
        assertEquals(UserProfile(nickname = "Ema", role = UserRole.PARENT), profiles.get())
    }

    @Test
    fun `a failed account deletion shows progress, puts the context back and leaves the editor open`() = runTest(dispatcher) {
        profiles.save(UserProfile(nickname = "Mari"))
        context.transformContext {
            it.copy(
                activePerson = PersonTarget.ManagedDependent("dep"),
                dateRange = DateRange("2026-08-01", "2026-08-20"),
                useCustomRange = true,
                monitoredSymptomIds = setOf(5L)
            )
        }
        val before = context.selectedContext.value
        val remote = CompletableDeferred<Boolean>()
        sync.deleteAccountAnswer = { remote.await() }
        val vm = viewModel()

        val result = async { vm.deleteAccount() }
        runCurrent()
        assertTrue(vm.refreshUiState().value.accountDeletionInProgress)
        assertEquals(PersonTarget.Self, context.selectedContext.value.activePerson)
        assertEquals(emptySet<Long>(), context.selectedContext.value.monitoredSymptomIds)

        remote.complete(false)
        assertFalse(result.await())
        assertEquals(before, context.selectedContext.value)
        assertFalse(vm.refreshUiState().value.accountDeletionInProgress)
        assertEquals("the profile follows the store only", "Mari", vm.uiState.value.profile.nickname)
    }

    @Test
    fun `a successful account deletion returns true and the profile follows the cleared store`() = runTest(dispatcher) {
        profiles.save(UserProfile(nickname = "Mari"))
        sync.deleteAccountAnswer = {
            profiles.save(UserProfile())
            true
        }
        val vm = viewModel()

        assertTrue(vm.deleteAccount())
        assertEquals(UserProfile(), vm.refreshUiState().value.profile)
        assertEquals(PersonTarget.Self, context.selectedContext.value.activePerson)
    }

    @Test
    fun `an account deletion before the own data has loaded is refused and nothing is deleted`() = runTest(dispatcher) {
        sync.currentUid.value = "kid"
        val vm = viewModel()
        assertEquals(OwnDataState.LOADING, vm.uiState.value.ownDataState)

        assertFalse(vm.deleteAccount())
        assertTrue(calls("deleteAccount").isEmpty())

        ownDataLoaded()
        assertTrue(vm.deleteAccount())
    }

    @Test
    fun `an active child with a linked parent and own data must request the deletion`() = runTest(dispatcher) {
        profiles.save(UserProfile(role = UserRole.CHILD))
        ownDataLoaded()
        sync.remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 1L, date = "2026-10-01", notes = "🤧"))
        val vm = viewModel()

        assertFalse(vm.deleteAccount())
        assertTrue(calls("deleteAccount").isEmpty())
    }

    @Test
    fun `a child without a linked parent deletes at once although the own mirror holds the other phone's records`() = runTest(dispatcher) {
        profiles.save(UserProfile(role = UserRole.CHILD))
        sync.currentUid.value = "kid"
        sync.linkedParentsSettled.value = true
        sync.linkedParentsLoaded.value = true
        sync.settledListenerKeys.value = MARK_COLLECTIONS.map { "self:$it" }.toSet()
        sync.remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 1L, date = "2026-10-01", notes = "🤧"))
        val vm = viewModel()

        assertFalse("no parent to ask", vm.uiState.value.hasOwnRemoteData)
        assertTrue(vm.deleteAccount())
        assertEquals(1, calls("deleteAccount").size)
    }

    @Test
    fun `the delete event keeps the deletion in progress until its outcome, then marks the account deleted until seen`() = runTest(dispatcher) {
        profiles.save(UserProfile(nickname = "Mari"))
        val remote = CompletableDeferred<Boolean>()
        sync.deleteAccountAnswer = {
            profiles.save(UserProfile())
            remote.await()
        }
        val vm = viewModel()

        vm.onEvent(ProfileEditorEvent.DeleteAccount)
        vm.onEvent(ProfileEditorEvent.DeleteAccount)
        runCurrent()
        assertTrue(vm.refreshUiState().value.accountDeletionInProgress)
        vm.onEvent(ProfileEditorEvent.Save(UserProfile(nickname = "Late")))
        assertTrue(calls("uploadCurrentProfile").isEmpty())

        remote.complete(true)
        runCurrent()
        val done = vm.refreshUiState().value
        assertTrue("closed from the state, also after a recreation", done.accountDeleted)
        assertFalse(done.accountDeletionInProgress)
        assertEquals(1, calls("deleteAccount").size)

        vm.onEvent(ProfileEditorEvent.DeletionSeen)
        assertFalse(vm.refreshUiState().value.accountDeleted)
    }

    @Test
    fun `while the delete event runs the editor keeps the profile from its start although the store is cleared`() = runTest(dispatcher) {
        profiles.save(UserProfile(nickname = "Mari", role = UserRole.PARENT))
        val remote = CompletableDeferred<Boolean>()
        sync.deleteAccountAnswer = {
            profiles.save(UserProfile())
            remote.await()
        }
        val vm = viewModel()
        val collector = launch { vm.uiState.collect { } }

        vm.onEvent(ProfileEditorEvent.DeleteAccount)
        runCurrent()
        assertEquals("the store is cleared before the Auth user goes", UserProfile(), profiles.get())
        val running = vm.uiState.value
        assertEquals("no first-setup form meanwhile", "Mari", running.profile.nickname)
        assertTrue(running.profile.isSetUp)
        assertTrue(running.accountDeletionInProgress)
        assertEquals("Mari", vm.refreshUiState().value.profile.nickname)

        remote.complete(false)
        runCurrent()
        collector.cancel()
    }

    @Test
    fun `a successful delete event marks the account deleted, and after it is seen the profile follows the cleared store`() = runTest(dispatcher) {
        profiles.save(UserProfile(nickname = "Mari"))
        val remote = CompletableDeferred<Boolean>()
        sync.deleteAccountAnswer = {
            profiles.save(UserProfile())
            remote.await()
        }
        val vm = viewModel()
        val collector = launch { vm.uiState.collect { } }

        vm.onEvent(ProfileEditorEvent.DeleteAccount)
        runCurrent()
        assertEquals("Mari", vm.uiState.value.profile.nickname)

        remote.complete(true)
        runCurrent()
        val done = vm.uiState.value
        assertTrue(done.accountDeleted)
        assertFalse(done.accountDeletionInProgress)
        assertEquals("held until the route has seen the deletion", "Mari", done.profile.nickname)
        assertEquals("Mari", vm.refreshUiState().value.profile.nickname)

        vm.onEvent(ProfileEditorEvent.DeletionSeen)
        runCurrent()
        assertFalse(vm.uiState.value.accountDeleted)
        assertEquals(UserProfile(), vm.uiState.value.profile)
        collector.cancel()
    }

    @Test
    fun `a failed delete event shows the live profile again`() = runTest(dispatcher) {
        profiles.save(UserProfile(nickname = "Mari", avatar = "🦊"))
        val remote = CompletableDeferred<Boolean>()
        sync.deleteAccountAnswer = { remote.await() }
        val vm = viewModel()
        val collector = launch { vm.uiState.collect { } }

        vm.onEvent(ProfileEditorEvent.DeleteAccount)
        runCurrent()
        profiles.save(UserProfile(nickname = "Mari", avatar = "🦊", pendingDeletion = true))
        runCurrent()
        assertFalse("held from the start", vm.uiState.value.profile.pendingDeletion)

        remote.complete(false)
        runCurrent()
        val after = vm.uiState.value
        assertFalse(after.accountDeletionInProgress)
        assertEquals("the live profile, which the failed deletion did not change", profiles.get(), after.profile)
        assertEquals("Mari", after.profile.nickname)
        collector.cancel()
    }

    @Test
    fun `a refused delete event holds nothing and the live profile shows`() = runTest(dispatcher) {
        profiles.save(UserProfile(nickname = "Mari"))
        sync.currentUid.value = "kid"
        val vm = viewModel()
        val collector = launch { vm.uiState.collect { } }

        vm.onEvent(ProfileEditorEvent.DeleteAccount)
        runCurrent()
        assertTrue(calls("deleteAccount").isEmpty())
        val refused = vm.uiState.value
        assertFalse(refused.accountDeletionInProgress)
        assertFalse(refused.accountDeleted)

        profiles.save(UserProfile(nickname = "Mari", avatar = "🐻"))
        runCurrent()
        assertEquals("the live profile, nothing held", profiles.get(), vm.uiState.value.profile)
        assertEquals(profiles.get(), vm.refreshUiState().value.profile)
        collector.cancel()
    }

    @Test
    fun `while another editor's deletion runs this one shows it in progress, saves nothing and starts no deletion`() = runTest(dispatcher) {
        profiles.save(UserProfile(nickname = "Mari"))
        val vm = viewModel()
        val collector = launch { vm.uiState.collect { } }
        sync.accountDeletionRunning.value = true
        runCurrent()

        assertTrue(vm.uiState.value.accountDeletionInProgress)
        vm.onEvent(ProfileEditorEvent.Save(UserProfile(nickname = "Late")))
        vm.onEvent(ProfileEditorEvent.DeleteAccount)
        vm.onEvent(ProfileEditorEvent.RequestRoleChange)
        vm.onEvent(ProfileEditorEvent.RequestAccountDeletion)
        runCurrent()

        assertEquals("Mari", profiles.get().nickname)
        assertTrue(calls("uploadCurrentProfile").isEmpty())
        assertTrue(calls("deleteAccount").isEmpty())
        assertTrue("no request outlives the deleted account", calls("requestRoleChange").isEmpty() && calls("requestAccountDeletion").isEmpty())
        assertFalse(vm.uiState.value.accountDeleted)
        collector.cancel()
    }

    @Test
    fun `while another editor's deletion clears the store this one keeps its edit form, then follows the cleared store`() = runTest(dispatcher) {
        profiles.save(UserProfile(nickname = "Mari"))
        val vm = viewModel()
        val collector = launch { vm.uiState.collect { } }
        sync.accountDeletionRunning.value = true
        runCurrent()

        profiles.save(UserProfile())
        runCurrent()
        val between = vm.uiState.value
        assertEquals("no first-setup form in between", "Mari", between.profile.nickname)
        assertTrue(between.accountDeletionInProgress)
        assertEquals(UserProfile(), profiles.get())

        sync.accountDeletionRunning.value = false
        runCurrent()
        assertEquals(UserProfile(), vm.uiState.value.profile)
        assertFalse(vm.uiState.value.accountDeletionInProgress)
        collector.cancel()
    }

    @Test
    fun `when another editor's deletion succeeds this one follows the cleared store, as it never ran its own`() = runTest(dispatcher) {
        profiles.save(UserProfile(nickname = "Mari"))
        val vm = viewModel()
        val collector = launch { vm.uiState.collect { } }
        sync.accountDeletionRunning.value = true
        runCurrent()

        profiles.save(UserProfile())
        sync.accountDeletionRunning.value = false
        runCurrent()

        val after = vm.uiState.value
        assertFalse(after.accountDeletionInProgress)
        assertFalse("only the editor that deleted closes", after.accountDeleted)
        assertEquals("no hold: the first setup follows", UserProfile(), after.profile)
        collector.cancel()
    }

    @Test
    fun `when another editor's deletion fails this one is the normal edit form again`() = runTest(dispatcher) {
        profiles.save(UserProfile(nickname = "Mari"))
        val vm = viewModel()
        val collector = launch { vm.uiState.collect { } }
        sync.accountDeletionRunning.value = true
        runCurrent()

        sync.accountDeletionRunning.value = false
        runCurrent()

        val after = vm.uiState.value
        assertFalse(after.accountDeletionInProgress)
        assertEquals("Mari", after.profile.nickname)
        vm.onEvent(ProfileEditorEvent.Save(UserProfile(nickname = "Mari Maasikas")))
        assertEquals("Mari Maasikas", profiles.get().nickname)
        vm.onEvent(ProfileEditorEvent.DeleteAccount)
        runCurrent()
        assertEquals(1, calls("deleteAccount").size)
        collector.cancel()
    }

    @Test
    fun `this editor's own delete event, which raises the shared flag too, keeps its hold until seen as before`() = runTest(dispatcher) {
        profiles.save(UserProfile(nickname = "Mari"))
        val remote = CompletableDeferred<Boolean>()
        sync.deleteAccountAnswer = {
            profiles.save(UserProfile())
            remote.await()
        }
        val vm = viewModel()
        val collector = launch { vm.uiState.collect { } }
        runCurrent()
        assertFalse("no deletion anywhere: as before", vm.uiState.value.accountDeletionInProgress)

        vm.onEvent(ProfileEditorEvent.DeleteAccount)
        runCurrent()
        val running = vm.uiState.value
        assertTrue(running.accountDeletionInProgress)
        assertEquals("Mari", running.profile.nickname)

        remote.complete(true)
        runCurrent()
        val done = vm.uiState.value
        assertTrue(done.accountDeleted)
        assertFalse(done.accountDeletionInProgress)
        assertEquals("the own hold outlasts the shared flag until seen", "Mari", done.profile.nickname)

        vm.onEvent(ProfileEditorEvent.DeletionSeen)
        runCurrent()
        assertEquals(UserProfile(), vm.uiState.value.profile)
        collector.cancel()
    }

    @Test
    fun `without a deletion the profile follows the store while collected`() = runTest(dispatcher) {
        profiles.save(UserProfile(nickname = "Mari"))
        val vm = viewModel()
        val collector = launch { vm.uiState.collect { } }
        runCurrent()

        profiles.save(UserProfile(nickname = "Mari", avatar = "🐻"))
        runCurrent()
        assertEquals("🐻", vm.uiState.value.profile.avatar)
        collector.cancel()
    }

    @Test
    fun `a failed delete event leaves the editor open and allows another try`() = runTest(dispatcher) {
        sync.deleteAccountResult = false
        val vm = viewModel()

        vm.onEvent(ProfileEditorEvent.DeleteAccount)
        runCurrent()
        val state = vm.refreshUiState().value
        assertFalse(state.accountDeleted)
        assertFalse(state.accountDeletionInProgress)

        vm.onEvent(ProfileEditorEvent.DeleteAccount)
        runCurrent()
        assertEquals(2, calls("deleteAccount").size)
    }

    @Test
    fun `a second account deletion while one runs is refused and deletes once`() = runTest(dispatcher) {
        val remote = CompletableDeferred<Boolean>()
        sync.deleteAccountAnswer = { remote.await() }
        val vm = viewModel()

        val first = async { vm.deleteAccount() }
        runCurrent()
        assertFalse(vm.deleteAccount())
        remote.complete(true)

        assertTrue(first.await())
        assertEquals(1, calls("deleteAccount").size)
    }
}
