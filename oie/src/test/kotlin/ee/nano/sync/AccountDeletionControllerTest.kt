package ee.nano.sync

import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.sync.AccountCommands
import ee.nano.testsupport.FakePersonCacheRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountDeletionControllerTest {

    private val context = object : ISelectedContextRepository {
        val flow = MutableStateFlow(SelectedAppContext(activePerson = PersonTarget.LinkedChild("child")))
        override val selectedContext: StateFlow<SelectedAppContext> = flow
        override fun updateContext(context: SelectedAppContext) { flow.value = context }
    }
    private val profile = FakeUserProfileRepository()
    private val sync = FakeSyncRoles().apply {
        linkedChildren.value = listOf(LinkedChild("child", "Mia", "🐱", 0))
        dependents.value = listOf(DependentPerson("dep", "Isa", "👴", 0))
    }
    private val selection = PersonSelectionState(context, FakePersonCacheRepository(profile), sync, sync, sync) {}
    private val hasOwnRemoteData = MutableStateFlow(false)
    private val ownDataState = MutableStateFlow(OwnDataState.READY)

    private val events = mutableListOf<String>()
    private fun filtersCleared() = selection.selectedChildUids.value.isEmpty() && selection.showOwnData.value

    private val monitoredSymptoms = ResettableState(
        snapshot = { events += "snapshot monitored"; { events += "restore monitored (filters restored: ${!filtersCleared()})" } },
        reset = { events += "reset monitored (filters cleared: ${filtersCleared()})" }
    )
    private val rangeAndOverlays = ResettableState(
        snapshot = { events += "snapshot range"; { events += "restore range (filters restored: ${!filtersCleared()})" } },
        reset = { events += "reset range (filters cleared: ${filtersCleared()})" }
    )

    private fun TestScope.controller(commands: AccountCommands = sync) = AccountDeletionController(
        backgroundScope, commands, profile, sync, { hasOwnRemoteData.value }, { ownDataState.value }, context, selection,
        monitoredSymptoms = monitoredSymptoms,
        rangeAndOverlays = rangeAndOverlays,
        forecastHorizonDays = 4
    )

    @Test
    fun `before the own data has loaded the deletion is refused and nothing is reset or deleted`() = runTest {
        selection.setActivePerson(PersonTarget.LinkedChild("child"))
        ownDataState.value = OwnDataState.LOADING
        val before = context.flow.value
        val deletion = controller()

        assertFalse(deletion.deleteAccount())

        assertTrue(sync.calls.none { it.name == "deleteAccount" })
        assertTrue(events.isEmpty())
        assertEquals(before, context.flow.value)
        assertFalse(deletion.accountDeletionInProgress.value)

        ownDataState.value = OwnDataState.FAILED
        assertFalse("a failed load is not loaded", deletion.deleteAccount())
        assertTrue(sync.calls.none { it.name == "deleteAccount" })

        ownDataState.value = OwnDataState.READY
        assertTrue(deletion.deleteAccount())
    }

    @Test
    fun `a closed account with parents and data is deleted once the own data has loaded`() = runTest {
        profile.save(UserProfile(nickname = "Mari", role = UserProfile.ROLE_CHILD, isInactive = true))
        sync.hasLinkedParents.value = true
        hasOwnRemoteData.value = true

        assertTrue(controller().deleteAccount())
        assertEquals(1, sync.calls.count { it.name == "deleteAccount" })
    }

    @Test
    fun `a failed deletion resets in the original order and restores in the same order`() = runTest {
        selection.setActivePerson(PersonTarget.LinkedChild("child"))
        sync.deleteAccountResult = false
        val before = context.flow.value
        val deletion = controller()

        assertFalse(deletion.deleteAccount())

        assertEquals(
            listOf(
                "snapshot monitored", "snapshot range",
                "reset monitored (filters cleared: false)", "reset range (filters cleared: true)",
                "restore monitored (filters restored: false)", "restore range (filters restored: true)",
            ),
            events
        )
        assertEquals(setOf("child"), selection.selectedChildUids.value)
        assertEquals(emptySet<String>(), selection.selectedDependentIds.value)
        assertFalse(selection.showOwnData.value)
        assertEquals(before, context.flow.value)
        assertFalse("the flag is released after a failure", deletion.accountDeletionInProgress.value)
    }

    @Test
    fun `a dependent's filters are restored too`() = runTest {
        selection.setActivePerson(PersonTarget.ManagedDependent("dep"))
        sync.deleteAccountResult = false

        assertFalse(controller().deleteAccount())

        assertEquals(setOf("dep"), selection.selectedDependentIds.value)
        assertEquals(emptySet<String>(), selection.selectedChildUids.value)
        assertFalse(selection.showOwnData.value)
    }

    @Test
    fun `a remote delete that throws restores the ui and releases the flag`() = runTest {
        selection.setActivePerson(PersonTarget.LinkedChild("child"))
        val before = context.flow.value
        val throwing = object : AccountCommands by sync {
            override suspend fun deleteAccount(): Boolean = throw IllegalStateException("network")
        }
        val deletion = controller(throwing)

        assertFalse(deletion.deleteAccount())

        assertEquals(setOf("child"), selection.selectedChildUids.value)
        assertEquals(before, context.flow.value)
        assertFalse(deletion.accountDeletionInProgress.value)
    }

    @Test
    fun `a second deletion while one runs is refused and touches nothing`() = runTest {
        val release = CompletableDeferred<Boolean>()
        val slow = object : AccountCommands by sync {
            override suspend fun deleteAccount(): Boolean = release.await()
        }
        val deletion = controller(slow)

        val first = async { deletion.deleteAccount() }
        runCurrent()
        assertTrue(deletion.accountDeletionInProgress.value)
        val eventsDuringFirst = events.toList()

        assertFalse(deletion.deleteAccount())
        assertEquals("the refused call snapshots and resets nothing", eventsDuringFirst, events)

        release.complete(true)
        assertTrue(first.await())
        assertFalse(deletion.accountDeletionInProgress.value)
    }

    @Test
    fun `a successful deletion leaves the reset ui and releases the flag`() = runTest {
        selection.setActivePerson(PersonTarget.LinkedChild("child"))
        val deletion = controller()

        assertTrue(deletion.deleteAccount())

        assertEquals(listOf("snapshot monitored", "snapshot range", "reset monitored (filters cleared: false)", "reset range (filters cleared: true)"), events)
        assertEquals(PersonTarget.Self, context.flow.value.activePerson)
        assertEquals(emptySet<String>(), selection.selectedChildUids.value)
        assertFalse(deletion.accountDeletionInProgress.value)
    }

    @Test
    fun `a child with linked parents and own data must request the deletion instead`() = runTest {
        profile.save(UserProfile(role = UserProfile.ROLE_CHILD))
        sync.hasLinkedParents.value = true
        hasOwnRemoteData.value = true

        assertFalse(controller().deleteAccount())

        assertTrue(events.isEmpty())
        assertFalse(FakeSyncRoles.Call("deleteAccount") in sync.calls)
    }
}
