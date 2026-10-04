package ee.nano.data.repository

import ee.nano.testsupport.FakeUserProfileRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class SelectedContextRepositoryImplTest {

    @Test
    fun `a cold start takes the saved monitored symptoms`() {
        val profile = FakeUserProfileRepository().apply { setMonitoredSymptomIds(setOf(3L, 5L)) }

        val repository = SelectedContextRepositoryImpl(profile)

        assertEquals(setOf(3L, 5L), repository.selectedContext.value.monitoredSymptomIds)
    }
}
