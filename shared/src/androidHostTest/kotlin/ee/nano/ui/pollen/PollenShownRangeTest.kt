package ee.nano.ui.pollen

import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.SelectedAppContext
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.recordingAppLog
import ee.nano.ui.common.PickerBounds
import ee.nano.ui.common.PeriodEnd
import ee.nano.ui.common.ShownPeriod
import ee.nano.ui.common.isSelectablePickerDay
import ee.nano.ui.common.isSelectablePickerYear
import ee.nano.ui.common.periodAfterEdit
import ee.nano.util.AppLanguage
import ee.nano.ui.common.pickerSeedRange
import ee.nano.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PollenShownRangeTest {

    private val today = "2026-10-16"

    @Test
    fun `a preset ends on the last measured day, as the screen shows it`() {
        val context = SelectedAppContext(
            dateRangePreset = DateRangePreset.DAYS_7,
            dateRange = DateRange("2026-10-10", today),
            lastMeasuredDate = "2026-10-12"
        )

        assertEquals(DateRange("2026-10-06", "2026-10-12"), pollenShownRange(context, today))
        assertEquals(DateRange("2026-10-06", "2026-10-12"), pickerSeedRange(context, today, shownRange = pollenShownRange(context, today)))
    }

    @Test
    fun `a preset with no measured day ends today`() {
        val context = SelectedAppContext(dateRangePreset = DateRangePreset.DAYS_7, lastMeasuredDate = null)

        assertEquals(DateRange("2026-10-10", today), pollenShownRange(context, today))
    }

    @Test
    fun `a timestamped or unreadable last measured day is read as its day or ignored`() {
        val stamped = SelectedAppContext(dateRangePreset = DateRangePreset.DAYS_7, lastMeasuredDate = "2026-10-12T00:00:00")
        val unreadable = SelectedAppContext(dateRangePreset = DateRangePreset.DAYS_7, lastMeasuredDate = "12.10.2026")

        assertEquals(DateRange("2026-10-06", "2026-10-12"), pollenShownRange(stamped, today))
        assertEquals(DateRange("2026-10-10", today), pollenShownRange(unreadable, today))
    }

    @Test
    fun `a custom range in the past is shown as chosen`() {
        val context = SelectedAppContext(useCustomRange = true, dateRange = DateRange("2026-10-01", "2026-10-12"), lastMeasuredDate = "2026-10-12")

        assertEquals(DateRange("2026-10-01", "2026-10-12"), pollenShownRange(context, today))
    }

    @Test
    fun `a custom end after today, set on Analuus, is shown as today`() {
        val context = SelectedAppContext(useCustomRange = true, dateRange = DateRange("2026-10-01", "2026-10-20"))

        assertEquals(DateRange("2026-10-01", today), pollenShownRange(context, today))
        assertEquals(DateRange("2026-10-01", "2026-10-20"), pickerSeedRange(context, today))
    }

    @Test
    fun `a custom range wholly after today is today alone`() {
        val context = SelectedAppContext(useCustomRange = true, dateRange = DateRange("2026-10-18", "2026-10-20"))

        assertEquals(DateRange(today, today), pollenShownRange(context, today))
    }

    @Test
    fun `Analuus keeps its own preset range`() {
        val context = SelectedAppContext(
            dateRangePreset = DateRangePreset.DAYS_7,
            dateRange = DateRange("2026-10-10", today),
            lastMeasuredDate = "2026-10-12"
        )

        assertEquals(DateRange("2026-10-10", today), pickerSeedRange(context, today))
    }

    @Test
    fun `today is the Tallinn day, so half past midnight there is already the next day`() {
        val tallinnToday = DateUtils.today(TestClock("2026-10-15T21:30:00Z"))
        assertEquals("2026-10-16", tallinnToday)

        val custom = SelectedAppContext(useCustomRange = true, dateRange = DateRange("2026-10-01", "2026-10-20"))
        assertEquals(DateRange("2026-10-01", "2026-10-16"), pollenShownRange(custom, tallinnToday))
        val bounds = PickerBounds(latestIso = tallinnToday)
        assertTrue(isSelectablePickerDay(DateUtils.isoToUtcMillis("2026-10-16")!!, bounds))
        assertFalse(isSelectablePickerDay(DateUtils.isoToUtcMillis("2026-10-17")!!, bounds))
        assertFalse(isSelectablePickerDay(DateUtils.isoToUtcMillis("2026-10-16")!!, PickerBounds(latestIso = "2026-10-15")))
    }

    @Test
    fun `while a switched city loads, a preset keeps the end of the window last loaded`() {
        val context = SelectedAppContext(dateRangePreset = DateRangePreset.DAYS_7, lastMeasuredDate = null)

        assertEquals(DateRange("2026-10-06", "2026-10-12"), pollenShownRange(context, today, loadedPresetEnd = "2026-10-12"))
        assertEquals(
            DateRange("2026-10-07", "2026-10-13"),
            pollenShownRange(context.copy(lastMeasuredDate = "2026-10-13"), today, loadedPresetEnd = "2026-10-12")
        )
    }

    @Test
    fun `an impossible last measured day ends the period today instead of throwing`() {
        val context = SelectedAppContext(dateRangePreset = DateRangePreset.DAYS_7, lastMeasuredDate = "2026-13-45")

        recordingAppLog { lines ->
            assertEquals(DateRange("2026-10-10", today), pollenShownRange(context, today))
            assertTrue(lines.any { "2026-13-45" in it.message })
        }
    }

    @Test
    fun `an edit writes back a stored end only while it fits, and an unreadable bound limits no year`() {
        val stored = SelectedAppContext(useCustomRange = true, dateRange = DateRange("2026-10-18", "2026-10-20"))
        val shown = ShownPeriod(DateRange(today, today), today)
        assertEquals(today to today, periodAfterEdit(PeriodEnd.END, today, stored, shown.range, shown))
        assertEquals("2026-10-12" to "2026-10-20", periodAfterEdit(PeriodEnd.START, "2026-10-12", stored, stored.dateRange, null))
        assertTrue(isSelectablePickerYear(2027, PickerBounds(latestIso = "2026-13-45")))
        assertFalse(isSelectablePickerYear(2027, PickerBounds(latestIso = today)))
    }

    @Test
    fun `the stats card labels a custom range by the shown days`() {
        val shown = pollenShownRange(SelectedAppContext(useCustomRange = true, dateRange = DateRange("2026-10-01", "2026-10-20")), today)

        assertEquals(
            "${DateUtils.isoToDisplay("2026-10-01")} - ${DateUtils.isoToDisplay(today)}",
            periodStatsLabel(DateRangePreset.DAYS_7, useCustomRange = true, shown.startIso, shown.endIso, AppLanguage.ET)
        )
        assertEquals(DateRangePreset.DAYS_7.label(AppLanguage.ET), periodStatsLabel(DateRangePreset.DAYS_7, false, null, null, AppLanguage.ET))
    }
}
