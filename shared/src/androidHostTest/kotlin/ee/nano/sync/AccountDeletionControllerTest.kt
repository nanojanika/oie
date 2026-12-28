package ee.nano.sync

import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.sync.AccountCommands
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
    private val sync = FakeSyncRoles()
    private val hasOwnRemoteData = MutableStateFlow(false)
    private val ownDataState = MutableStateFlow(OwnDataState.READY)

    private val chosen = SelectedAppContext(
        activePerson = PersonTarget.LinkedChild("child"),
        station = PollenStation.JOHVI,
        dateRange = DateRange("2026-08-01", "2026-08-20"),
        dateRangePreset = DateRangePreset.DAYS_7,
        useCustomRange = true,
        monitoredSymptomIds = setOf(5L),
        chosenCourses = mapOf(PersonTarget.LinkedChild("child") to setOf(9L)),
    )

    private fun TestScope.controller(commands: AccountCommands = sync) = AccountDeletionController(
        backgroundScope,
        commands,
        profile,
        sync,
        { hasOwnRemoteData.value },
        { ownDataState.value },
        context
    )

    private fun assertReset() {
        val reset = context.flow.value
        assertEquals(PersonTarget.Self, reset.activePerson)
        assertEquals(DateRange(), reset.dateRange)
        assertEquals(DateRangePreset.DAYS_30, reset.dateRangePreset)
        assertFalse(reset.useCustomRange)
        assertEquals(emptySet<Long>(), reset.monitoredSymptomIds)
        assertEquals(emptyMap<PersonTarget, Set<Long>>(), reset.chosenCourses)
    }

    @Test
    fun `before the own data has loaded the deletion is refused and nothing is reset or deleted`() = runTest {
        context.flow.value = chosen
        ownDataState.value = OwnDataState.LOADING
        val deletion = controller()

        assertFalse(deletion.deleteAccount())

        assertTrue(sync.calls.none { it.name == "deleteAccount" })
        assertEquals(chosen, context.flow.value)
        assertFalse(deletion.accountDeletionInProgress.value)

        ownDataState.value = OwnDataState.FAILED
        assertFalse("a failed load is not loaded", deletion.deleteAccount())
        assertTrue(sync.calls.none { it.name == "deleteAccount" })

        ownDataState.value = OwnDataState.READY
        assertTrue(deletion.deleteAccount())
    }

    @Test
    fun `a closed account with parents and data is deleted once the own data has loaded`() = runTest {
        profile.save(UserProfile(nickname = "Mari", role = UserRole.CHILD, isInactive = true))
        sync.hasLinkedParents.value = true
        hasOwnRemoteData.value = true

        assertTrue(controller().deleteAccount())
        assertEquals(1, sync.calls.count { it.name == "deleteAccount" })
    }

    @Test
    fun `a failed deletion resets the whole context while it runs and puts it back exactly`() = runTest {
        context.flow.value = chosen
        val release = CompletableDeferred<Boolean>()
        val slow = object : AccountCommands by sync {
            override suspend fun deleteAccount(): Boolean = release.await()
        }
        val deletion = controller(slow)

        val result = async { deletion.deleteAccount() }
        runCurrent()
        assertReset()
        assertTrue(deletion.accountDeletionInProgress.value)

        release.complete(false)
        assertFalse(result.await())
        assertEquals(chosen, context.flow.value)
        assertFalse("the flag is released after a failure", deletion.accountDeletionInProgress.value)
    }

    @Test
    fun `a failed deletion keeps a field another writer changed while it ran`() = runTest {
        context.flow.value = chosen
        val release = CompletableDeferred<Boolean>()
        val slow = object : AccountCommands by sync {
            override suspend fun deleteAccount(): Boolean = release.await()
        }
        val deletion = controller(slow)

        val result = async { deletion.deleteAccount() }
        runCurrent()
        context.flow.value = context.flow.value.copy(lastMeasuredDate = "2026-10-07", activePerson = PersonTarget.ManagedDependent("dep"))
        release.complete(false)

        assertFalse(result.await())
        assertEquals(chosen.copy(lastMeasuredDate = "2026-10-07", activePerson = PersonTarget.ManagedDependent("dep")), context.flow.value)
    }

    @Test
    fun `a remote delete that throws restores the context and releases the flag`() = runTest {
        context.flow.value = chosen
        val throwing = object : AccountCommands by sync {
            override suspend fun deleteAccount(): Boolean = throw IllegalStateException("network")
        }
        val deletion = controller(throwing)

        assertFalse(deletion.deleteAccount())

        assertEquals(chosen, context.flow.value)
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
        context.flow.value = chosen

        assertFalse(deletion.deleteAccount())
        assertEquals("the refused call resets nothing", chosen, context.flow.value)

        release.complete(true)
        assertTrue(first.await())
        assertFalse(deletion.accountDeletionInProgress.value)
    }

    @Test
    fun `a successful deletion leaves the reset context and releases the flag`() = runTest {
        context.flow.value = chosen
        val deletion = controller()

        assertTrue(deletion.deleteAccount())

        assertReset()
        assertFalse(deletion.accountDeletionInProgress.value)
    }

    @Test
    fun `a child with linked parents and own data must request the deletion instead`() = runTest {
        profile.save(UserProfile(role = UserRole.CHILD))
        sync.hasLinkedParents.value = true
        hasOwnRemoteData.value = true

        context.flow.value = chosen

        assertFalse(controller().deleteAccount())

        assertEquals(chosen, context.flow.value)
        assertFalse(FakeSyncRoles.Call("deleteAccount") in sync.calls)
    }
}
