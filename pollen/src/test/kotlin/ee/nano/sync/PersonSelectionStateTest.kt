package ee.nano.sync

import ee.nano.domain.model.DateRange
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_DEPENDENT
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.testsupport.FakePersonCacheRepository
import ee.nano.testsupport.FakeSyncRoles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Test

class PersonSelectionStateTest {

    private val context = object : ISelectedContextRepository {
        val flow = MutableStateFlow(SelectedAppContext())
        override val selectedContext: StateFlow<SelectedAppContext> = flow
        override fun updateContext(context: SelectedAppContext) { flow.value = context }
    }
    private val personCache = FakePersonCacheRepository()
    private val sync = FakeSyncRoles().apply {
        currentUid.value = "me"
        linkedChildren.value = listOf(LinkedChild("child", "Mia", "🐱", 0))
        dependents.value = listOf(DependentPerson("dep", "Isa", "👴", 0))
    }
    private val selection = PersonSelectionState(context, personCache, sync, sync, sync)

    private fun active() = context.flow.value.activePerson

    @Test
    fun `selecting a person sets the filters and updates the shared context`() {
        selection.setActivePerson(PersonTarget.LinkedChild("child"))
        assertEquals(setOf("child") to emptySet<String>(), selection.selectedChildUids.value to selection.selectedDependentIds.value)
        assertEquals(false, selection.showOwnData.value)
        assertEquals(PersonTarget.LinkedChild("child"), active())

        selection.setActivePerson(PersonTarget.ManagedDependent("dep"))
        assertEquals(emptySet<String>() to setOf("dep"), selection.selectedChildUids.value to selection.selectedDependentIds.value)

        selection.setActivePerson(PersonTarget.Self)
        assertEquals(emptySet<String>() to emptySet<String>(), selection.selectedChildUids.value to selection.selectedDependentIds.value)
        assertEquals(true, selection.showOwnData.value)
    }

    @Test
    fun `an exclusive selection resolves the uid from the lists, then the cache, else assumes a child`() {
        selection.selectExclusivePerson("dep")
        assertEquals(PersonTarget.ManagedDependent("dep"), active())
        selection.selectExclusivePerson("me")
        assertEquals(PersonTarget.Self, active())
        personCache.savePersonType("cachedDep", TYPE_DEPENDENT)
        selection.selectExclusivePerson("cachedDep")
        assertEquals(PersonTarget.ManagedDependent("cachedDep"), active())
        selection.selectExclusivePerson("unknown")
        assertEquals(PersonTarget.LinkedChild("unknown"), active())
        selection.selectExclusivePerson(null)
        assertEquals(PersonTarget.Self, active())
    }

    @Test
    fun `toggling the active child or dependent goes back to self`() {
        selection.mirror(context.flow.value)
        selection.toggleChildSelection("child")
        selection.mirror(context.flow.value)
        selection.toggleChildSelection("child")
        assertEquals(PersonTarget.Self, active())
    }

    @Test
    fun `leaving a removed person selects self only when that person is active, and the mirrored filters follow`() {
        selection.setActivePerson(PersonTarget.ManagedDependent("dep"))
        selection.mirror(context.flow.value)

        context.leaveIfActive(PersonTarget.LinkedChild("child"))
        assertEquals(PersonTarget.ManagedDependent("dep"), active())
        context.leaveIfActive(PersonTarget.ManagedDependent("dep"))
        assertEquals(PersonTarget.Self, active())
        assertEquals(setOf("dep"), selection.selectedDependentIds.value)
        selection.mirror(context.flow.value)
        assertEquals(emptySet<String>(), selection.selectedDependentIds.value)
        assertEquals(true, selection.showOwnData.value)
    }

    @Test
    fun `a context reset and restored by another writer moves the filters and puts them back`() {
        selection.setActivePerson(PersonTarget.LinkedChild("child"))
        selection.mirror(context.flow.value)
        val before = context.flow.value

        context.updateContext(before.copy(activePerson = PersonTarget.Self))
        selection.mirror(context.flow.value)
        assertEquals(emptySet<String>(), selection.selectedChildUids.value)
        assertEquals(true, selection.showOwnData.value)

        context.updateContext(before)
        selection.mirror(context.flow.value)
        assertEquals(setOf("child"), selection.selectedChildUids.value)
        assertEquals(false, selection.showOwnData.value)
    }

    @Test
    fun `a person change keeps a context write the mirror has not caught up with`() {
        val newRange = DateRange.of("2026-01-01", "2026-01-31")
        context.updateContext(context.flow.value.copy(dateRange = newRange))

        selection.setActivePerson(PersonTarget.LinkedChild("child"))

        assertEquals(newRange, context.flow.value.dateRange)
        assertEquals(PersonTarget.LinkedChild("child"), active())
    }
}
