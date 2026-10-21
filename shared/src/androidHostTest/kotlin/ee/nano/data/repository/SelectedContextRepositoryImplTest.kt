package ee.nano.data.repository

import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.model.DateRange
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.TestClock
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.TimeZone

class SelectedContextRepositoryImplTest {

    @Test
    fun `a cold start takes the saved monitored symptoms`() {
        val profile = FakeUserProfileRepository().apply { setMonitoredSymptomIds(setOf(3L, 5L)) }

        val repository = SelectedContextRepositoryImpl(profile, TestClock("2026-05-09T09:00:00Z"))

        assertEquals(setOf(3L, 5L), repository.selectedContext.value.monitoredSymptomIds)
    }

    @Test
    fun `a cold start's 30 days end on the clock's Tallinn day whatever the device zone`() {
        val originalZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            val clock = TestClock("2026-05-09T21:30:00Z")

            val context = SelectedContextRepositoryImpl(FakeUserProfileRepository(), clock).selectedContext.value

            assertEquals(DateRangePreset.DAYS_30, context.dateRangePreset)
            assertEquals(DateRange("2026-04-11", "2026-05-10"), context.dateRange)
        } finally {
            TimeZone.setDefault(originalZone)
        }
    }
}
