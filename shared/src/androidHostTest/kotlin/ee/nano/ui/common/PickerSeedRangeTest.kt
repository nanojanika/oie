package ee.nano.ui.common

import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.SelectedAppContext
import org.junit.Assert.assertEquals
import org.junit.Test

class PickerSeedRangeTest {

    @Test
    fun `a preset shows the context's range, not one day more`() {
        val context = SelectedAppContext(
            dateRangePreset = DateRangePreset.DAYS_30,
            useCustomRange = false,
            dateRange = DateRange("2026-09-17", "2026-10-16"),
        )

        assertEquals(DateRange("2026-09-17", "2026-10-16"), pickerSeedRange(context, today = "2026-10-16"))
    }

    @Test
    fun `a custom range shows as chosen`() {
        val context = SelectedAppContext(useCustomRange = true, dateRange = DateRange("2026-10-01", "2026-10-05"))

        assertEquals(DateRange("2026-10-01", "2026-10-05"), pickerSeedRange(context, today = "2026-10-16"))
    }

    @Test
    fun `an incomplete range falls back to the preset's days up to today`() {
        val context = SelectedAppContext(dateRangePreset = DateRangePreset.DAYS_7, dateRange = DateRange())

        assertEquals(DateRange("2026-10-10", "2026-10-16"), pickerSeedRange(context, today = "2026-10-16"))
    }
}
