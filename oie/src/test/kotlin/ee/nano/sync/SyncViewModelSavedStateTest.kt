package ee.nano.sync

import androidx.lifecycle.SavedStateHandle
import ee.nano.data.repository.SelectedContextRepositoryImpl
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.PersonTarget
import ee.nano.sync.SyncViewModel.Companion.KEY_ACTIVE_PERSON
import ee.nano.testsupport.FakePersonCacheRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.syncViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncViewModelSavedStateTest {

    private val dispatcher = StandardTestDispatcher()
    private val profileStore = FakeUserProfileRepository()
    private val sync = FakeSyncRoles().apply { currentUid.value = "parent" }

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(savedState: SavedStateHandle) = SelectedContextRepositoryImpl(profileStore).let { context ->
        context to syncViewModel(
            profileStore = profileStore, personCache = FakePersonCacheRepository(profileStore), contextRepo = context, sync = sync,
            savedState = savedState,
        ).also { dispatcher.scheduler.runCurrent() }
    }

    @Test
    fun `the active person is saved, and a rebuilt view model puts it back into the shared context and the filters`() {
        val handle = SavedStateHandle()
        val (_, first) = viewModel(handle)
        first.setActivePerson(PersonTarget.LinkedChild("kid"))
        dispatcher.scheduler.runCurrent()
        assertEquals("child:kid", handle[KEY_ACTIVE_PERSON])

        val (context, restored) = viewModel(SavedStateHandle(mapOf(KEY_ACTIVE_PERSON to handle.get<String>(KEY_ACTIVE_PERSON))))

        assertEquals(PersonTarget.LinkedChild("kid"), context.selectedContext.value.activePerson)
        assertEquals(setOf("kid"), restored.selectedChildUids.value)
        assertEquals(false, restored.showOwnData.value)
        assertEquals("child:kid", handle[KEY_ACTIVE_PERSON])
    }

    @Test
    fun `a managed dependent is restored too`() {
        val (context, restored) = viewModel(SavedStateHandle(mapOf(KEY_ACTIVE_PERSON to "dependent:dep-1")))

        assertEquals(PersonTarget.ManagedDependent("dep-1"), context.selectedContext.value.activePerson)
        assertEquals(setOf("dep-1"), restored.selectedDependentIds.value)
    }

    @Test
    fun `a restored child who was unlinked meanwhile is left for Self once the children are known`() {
        val (context, restored) = viewModel(SavedStateHandle(mapOf(KEY_ACTIVE_PERSON to "child:gone")))
        assertEquals(PersonTarget.LinkedChild("gone"), context.selectedContext.value.activePerson)

        sync.linkedChildrenLoaded.value = true
        dispatcher.scheduler.runCurrent()

        assertEquals(PersonTarget.Self, context.selectedContext.value.activePerson)
        assertEquals(emptySet<String>(), restored.selectedChildUids.value)
    }

    @Test
    fun `a restored dependent who still exists stays once the dependents are known`() {
        sync.dependents.value = listOf(DependentPerson(id = "dep-1", nickname = "Mia", avatar = "🐱", colorIndex = 0))
        val (context, _) = viewModel(SavedStateHandle(mapOf(KEY_ACTIVE_PERSON to "dependent:dep-1")))

        sync.dependentsSettled.value = true
        dispatcher.scheduler.runCurrent()

        assertEquals(PersonTarget.ManagedDependent("dep-1"), context.selectedContext.value.activePerson)
    }

    @Test
    fun `no saved person or a malformed one leaves Self`() {
        listOf(SavedStateHandle(), SavedStateHandle(mapOf(KEY_ACTIVE_PERSON to "child:")), SavedStateHandle(mapOf(KEY_ACTIVE_PERSON to "x"))).forEach { handle ->
            val (context, restored) = viewModel(handle)

            assertEquals(PersonTarget.Self, context.selectedContext.value.activePerson)
            assertEquals(emptySet<String>(), restored.selectedChildUids.value)
            assertEquals("self", handle[KEY_ACTIVE_PERSON])
        }
    }

    @Test
    fun `the saved key round-trips every person`() {
        listOf(PersonTarget.Self, PersonTarget.LinkedChild("u:1"), PersonTarget.ManagedDependent("d")).forEach {
            assertEquals(it, personTargetFromSavedKey(it.toSavedKey()))
        }
        assertNull(personTargetFromSavedKey(null))
        assertNull(personTargetFromSavedKey("dependent:"))
    }

    @Test
    fun `an expanded section header is saved and a rebuilt view model shows it expanded`() {
        val handle = SavedStateHandle()
        val (_, first) = viewModel(handle)
        first.setOieHeaderExpanded(true)
        first.setAnalysisHeaderExpanded(true)

        val (_, restored) = viewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))

        assertEquals(true, restored.oieHeaderExpanded.value)
        assertEquals(true, restored.analysisHeaderExpanded.value)
        assertEquals(false, restored.forecastHeaderExpanded.value)
        assertEquals(false, restored.diaryHeaderExpanded.value)
    }
}
