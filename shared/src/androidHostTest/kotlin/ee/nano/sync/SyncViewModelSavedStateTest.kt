package ee.nano.sync

import androidx.lifecycle.SavedStateHandle
import ee.nano.testsupport.daysAgo
import ee.nano.testsupport.today
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.personTargetFromSavedKey
import ee.nano.domain.model.toSavedKey
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.sync.SyncViewModel.Companion.KEY_ACTIVE_PERSON
import ee.nano.testsupport.FakePersonCacheRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.syncViewModel
import ee.nano.testsupport.selectedContextRepository
import ee.nano.util.DateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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

    private fun viewModel(savedState: SavedStateHandle) = selectedContextRepository(profileStore).let { context ->
        context to syncViewModel(
            profileStore = profileStore,
            personCache = FakePersonCacheRepository(profileStore),
            contextRepo = context,
            sync = sync,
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
    fun `the filters follow a person another writer sets in the shared context`() {
        val handle = SavedStateHandle()
        val (context, vm) = viewModel(handle)
        vm.setActivePerson(PersonTarget.ManagedDependent("dep"))
        dispatcher.scheduler.runCurrent()

        context.leaveIfActive(PersonTarget.ManagedDependent("dep"))
        dispatcher.scheduler.runCurrent()
        assertEquals(emptySet<String>(), vm.selectedDependentIds.value)
        assertEquals(true, vm.showOwnData.value)
        assertEquals("process death restores Self, not the deleted person", "self", handle.get<String>(KEY_ACTIVE_PERSON))

        context.transformContext { it.copy(activePerson = PersonTarget.LinkedChild("kid")) }
        dispatcher.scheduler.runCurrent()
        assertEquals(setOf("kid"), vm.selectedChildUids.value)
        assertEquals(false, vm.showOwnData.value)

        context.leaveIfActive(PersonTarget.ManagedDependent("dep"))
        dispatcher.scheduler.runCurrent()
        assertEquals("another person than the one left stays", PersonTarget.LinkedChild("kid"), context.selectedContext.value.activePerson)
    }

    @Test
    fun `the chosen medicine courses are kept for each person and are still there after a restart`() {
        val (context, first) = viewModel(SavedStateHandle())
        val mari = PersonTarget.LinkedChild("mari")
        first.toggleMedicationCourse(1L)
        first.setActivePerson(mari)
        dispatcher.scheduler.runCurrent()
        first.toggleMedicationCourse(2L)
        first.toggleMedicationCourse(3L)
        assertEquals(mapOf(PersonTarget.Self to setOf(1L), mari to setOf(2L, 3L)), context.selectedContext.value.chosenCourses)

        val (restarted, second) = viewModel(SavedStateHandle(mapOf(KEY_ACTIVE_PERSON to "child:mari")))
        assertEquals(context.selectedContext.value.chosenCourses, restarted.selectedContext.value.chosenCourses)

        second.showEveryMedicationCourse()
        assertEquals(mapOf(PersonTarget.Self to setOf(1L)), profileStore.getChosenCourses())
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
        listOf(
            SavedStateHandle(),
            SavedStateHandle(mapOf(KEY_ACTIVE_PERSON to "child:")),
            SavedStateHandle(mapOf(KEY_ACTIVE_PERSON to "x"))
        ).forEach { handle ->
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
        assertNull(personTargetFromSavedKey("dependent: "))
    }

    private fun copyOf(handle: SavedStateHandle) = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })

    @Test
    fun `a chosen preset is saved, and a rebuilt view model puts it back from today`() {
        val handle = SavedStateHandle()
        val (_, first) = viewModel(handle)
        first.setDateRangePreset(DateRangePreset.SEASON)
        dispatcher.scheduler.runCurrent()
        assertEquals("SEASON", handle[SavedPeriod.KEY_PRESET])
        assertNull(handle[SavedPeriod.KEY_START])

        val (context, restored) = viewModel(copyOf(handle))

        val restoredContext = context.selectedContext.value
        assertEquals(DateRangePreset.SEASON, restoredContext.dateRangePreset)
        assertEquals(false, restoredContext.useCustomRange)
        assertEquals(DateRange.of(DateUtils.daysAgo(89), DateUtils.today()), restoredContext.dateRange)
        assertEquals(DateUtils.daysAgo(89), restored.sharedStartDate.value)
        assertEquals(DateUtils.today(), restored.sharedEndDate.value)
    }

    @Test
    fun `a custom range is saved with its dates and its preset, and restored as they were`() {
        val handle = SavedStateHandle()
        val (_, first) = viewModel(handle)
        first.setDateRangePreset(DateRangePreset.DAYS_7)
        first.setSharedDateRange("2026-08-20", "2026-08-01")
        dispatcher.scheduler.runCurrent()
        assertEquals("2026-08-01", handle[SavedPeriod.KEY_START])
        assertEquals("2026-08-20", handle[SavedPeriod.KEY_END])

        val (context, restored) = viewModel(copyOf(handle))

        val restoredContext = context.selectedContext.value
        assertEquals(DateRangePreset.DAYS_7, restoredContext.dateRangePreset)
        assertEquals(true, restoredContext.useCustomRange)
        assertEquals(DateRange("2026-08-01", "2026-08-20"), restoredContext.dateRange)
        assertEquals("2026-08-01" to "2026-08-20", restored.sharedStartDate.value to restored.sharedEndDate.value)
    }

    @Test
    fun `a restored custom range reaches the shared context in one write`() {
        val context = selectedContextRepository(profileStore)
        val seen = mutableListOf<Pair<DateRangePreset, Boolean>>()
        val stored = context
        val recording = object : ISelectedContextRepository by stored {
            override fun updateContext(context: SelectedAppContext) {
                val before = stored.selectedContext.value
                if (context.copy(lastMeasuredDate = before.lastMeasuredDate) != before) {
                    seen += context.dateRangePreset to context.useCustomRange
                }
                stored.updateContext(context)
            }
            override fun transformContext(transform: (SelectedAppContext) -> SelectedAppContext) {
                updateContext(transform(stored.selectedContext.value))
            }
        }
        syncViewModel(
            profileStore = profileStore,
            personCache = FakePersonCacheRepository(profileStore),
            contextRepo = recording,
            sync = sync,
            savedState = SavedStateHandle(
                mapOf(
                    SavedPeriod.KEY_PRESET to "SEASON", SavedPeriod.KEY_START to "2026-08-01", SavedPeriod.KEY_END to "2026-08-20"
                )
            ),
        )
        dispatcher.scheduler.runCurrent()

        assertEquals(listOf(DateRangePreset.SEASON to true), seen)
    }

    @Test
    fun `no saved period leaves 30 days and saves it`() {
        val handle = SavedStateHandle()
        val (context, _) = viewModel(handle)

        assertEquals(DateRangePreset.DAYS_30, context.selectedContext.value.dateRangePreset)
        assertEquals(false, context.selectedContext.value.useCustomRange)
        assertEquals("DAYS_30", handle[SavedPeriod.KEY_PRESET])
    }

    @Test
    fun `an unknown preset is 30 days and malformed custom dates keep only the preset`() {
        val (unknown, _) = viewModel(SavedStateHandle(mapOf(SavedPeriod.KEY_PRESET to "YEAR")))
        assertEquals(DateRangePreset.DAYS_30, unknown.selectedContext.value.dateRangePreset)

        listOf("2026-13-01", "2026-02-30", "2026-08-01x", "").forEach { bad ->
            val (context, _) = viewModel(
                SavedStateHandle(
                    mapOf(
                        SavedPeriod.KEY_PRESET to "DAYS_7", SavedPeriod.KEY_START to bad, SavedPeriod.KEY_END to "2026-08-20"
                    )
                )
            )
            assertEquals(DateRangePreset.DAYS_7, context.selectedContext.value.dateRangePreset)
            assertEquals("$bad is not a custom start", false, context.selectedContext.value.useCustomRange)
        }
    }

    @Test
    fun `a recreation with the process alive leaves the live period as it is`() {
        val handle = SavedStateHandle()
        val context = selectedContextRepository(profileStore)
        val build = {
            syncViewModel(
                profileStore = profileStore,
                personCache = FakePersonCacheRepository(profileStore),
                contextRepo = context,
                sync = sync,
                savedState = handle,
            ).also { dispatcher.scheduler.runCurrent() }
        }
        build().setSharedDateRange("2026-08-01", "2026-08-20")
        dispatcher.scheduler.runCurrent()
        val live = context.selectedContext.value

        val rebuilt = build()

        assertSame("the same context object: nothing was written", live, context.selectedContext.value)
        assertEquals("2026-08-01" to "2026-08-20", rebuilt.sharedStartDate.value to rebuilt.sharedEndDate.value)
    }
}
