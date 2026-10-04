package ee.nano.sync

import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.testsupport.FakePersonCacheRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountDeletionControllerTest {

    private val context = object : ISelectedContextRepository {
        val flow = MutableStateFlow(SelectedAppContext(activePerson = PersonTarget.LinkedChild("child")))
        override val selectedContext: StateFlow<SelectedAppContext> = flow
        override fun updateContext(context: SelectedAppContext) { flow.value = context }
    }
    private val profile = FakeUserProfileRepository()
    private val sync = FakeSyncRoles().apply { linkedChildren.value = listOf(LinkedChild("child", "Mia", "🐱", 0)) }
    private val selection = PersonSelectionState(context, FakePersonCacheRepository(profile), sync, sync, sync) {}
    private val hasOwnRemoteData = MutableStateFlow(false)
    private val events = mutableListOf<String>()

    private fun TestScope.controller() = AccountDeletionController(
        backgroundScope, sync, profile, sync, hasOwnRemoteData, context, selection,
        snapshotFacadeState = { events += "snapshot"; { events += "restore" } },
        resetFacadeState = { events += "reset" },
        forecastHorizonDays = 4
    )

    @Test
    fun `a failed deletion resets the ui at once and puts it all back`() = runTest {
        selection.setActivePerson(PersonTarget.LinkedChild("child"))
        sync.deleteAccountResult = false
        val before = context.flow.value

        assertFalse(controller().deleteAccount())

        assertEquals(listOf("snapshot", "reset", "restore"), events)
        assertEquals(setOf("child"), selection.selectedChildUids.value)
        assertEquals(before, context.flow.value)
    }

    @Test
    fun `a successful deletion leaves the reset ui and releases the flag`() = runTest {
        selection.setActivePerson(PersonTarget.LinkedChild("child"))
        val deletion = controller()

        assertTrue(deletion.deleteAccount())

        assertEquals(listOf("snapshot", "reset"), events)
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
