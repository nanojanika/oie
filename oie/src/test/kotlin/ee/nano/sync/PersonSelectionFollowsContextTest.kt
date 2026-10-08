package ee.nano.sync

import ee.nano.data.repository.SelectedContextRepositoryImpl
import ee.nano.domain.model.PersonTarget
import ee.nano.testsupport.FakePersonCacheRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class PersonSelectionFollowsContextTest {

    private val profiles = FakeUserProfileRepository()
    private val context = SelectedContextRepositoryImpl(profiles)
    private val sync = FakeSyncRoles()

    private fun selection() = PersonSelectionState(context, FakePersonCacheRepository(profiles), sync, sync, sync)

    @Test
    fun `a selection built while the context holds a child starts on that child`() {
        context.transformContext { it.copy(activePerson = PersonTarget.LinkedChild("c1")) }

        val selection = selection()

        assertEquals(setOf("c1"), selection.selectedChildUids.value)
        assertEquals(emptySet<String>(), selection.selectedDependentIds.value)
        assertEquals(false, selection.showOwnData.value)
    }
}
