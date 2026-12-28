package ee.nano.util

import ee.nano.domain.enum.DateRangePreset
import ee.nano.testsupport.TestClock
import ee.nano.ui.common.pickerOpeningMonthMillis
import ee.nano.ui.diary.CalendarUiState
import ee.nano.ui.diary.takenLogOverlayStartMonth
import ee.nano.ui.pollen.formatMeasuredTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlinx.datetime.YearMonth
import java.util.TimeZone

class OneAppZoneTest {

    private val originalZone: TimeZone = TimeZone.getDefault()

    @After
    fun tearDown() {
        TimeZone.setDefault(originalZone)
    }

    private fun deviceZone(id: String) = TimeZone.setDefault(TimeZone.getTimeZone(id))

    @Test
    fun `the model-run time is a Tallinn wall-clock time`() {
        deviceZone("America/New_York")

        assertEquals("2026-05-10 00:30:00", DateUtils.parseIsoUtcInstantToBasis("2026-05-09T21:30:00Z"))
        assertEquals("winter time is UTC+2", "2026-01-10 00:30:00", DateUtils.parseIsoUtcInstantToBasis("2026-01-09T22:30:00Z"))
        assertNull(DateUtils.parseIsoUtcInstantToBasis("not an instant"))
    }

    @Test
    fun `a preset range ends on the given day`() {
        assertEquals("10.04.2026,10.05.2026", DateRangePreset.DAYS_30.toRange("2026-05-10"))
        assertEquals("19.04.2026,10.05.2026", DateRangePreset.DAYS_7.toRange("2026-05-10", extraDays = 14))
    }

    @Test
    fun `a clock's today is Tallinn's day in a zone far east or far west of it`() {
        val lateEvening = TestClock("2026-05-09T20:30:00Z")
        val pastMidnight = TestClock("2026-05-09T21:30:00Z")
        for (zone in listOf("Pacific/Kiritimati", "Etc/GMT+12")) {
            deviceZone(zone)

            assertEquals(zone, "2026-05-09", DateUtils.today(lateEvening))
            assertEquals(zone, "2026-05-10", DateUtils.today(pastMidnight))
        }
    }

    @Test
    fun `the taken-log manager opens on the calendar's month, else on the month of the given today`() {
        val ready = CalendarUiState.Ready(year = 2026, month = 9, monthLabel = "september 2026", days = emptyList())

        assertEquals(YearMonth(2026, 9), takenLogOverlayStartMonth(ready, today = "2026-11-01"))
        assertEquals(YearMonth(2026, 11), takenLogOverlayStartMonth(CalendarUiState.Loading, today = "2026-11-01"))
    }

    @Test
    fun `a date picker with no date opens on the month of the given today`() {
        val selected = DateUtils.isoToUtcMillis("2026-03-15")

        assertEquals(selected, pickerOpeningMonthMillis(selected, today = "2026-11-01"))
        assertEquals(DateUtils.isoToUtcMillis("2026-11-01"), pickerOpeningMonthMillis(null, today = "2026-11-01"))
    }

    @Test
    fun `a measured time is shown as written, even inside the device zone's DST gap`() {
        deviceZone("Europe/Tallinn")

        assertEquals(measured("29.03.2026, 03:30"), formatMeasuredTime("2026-03-29 03:30:00", AppLanguage.ET))
        assertEquals("anything after the seconds is ignored", measured("10.05.2026, 00:00"), formatMeasuredTime("2026-05-10 00:00:00.0", AppLanguage.ET))
    }

    @Test
    fun `a measured time reads like the lenient parser before it`() {
        assertEquals("24:00 is 00:00 the next day", measured("01.06.2026, 00:00"), formatMeasuredTime("2026-05-31 24:00:00", AppLanguage.ET))
        assertEquals("one-digit fields", measured("01.05.2026, 07:05"), formatMeasuredTime("2026-5-1 7:5:0", AppLanguage.ET))
        assertEquals(
            "English uses the same shape",
            "${AppStrings.get("season.measured", AppLanguage.EN)}10.05.2026, 13:00",
            formatMeasuredTime("2026-05-10 13:00:00", AppLanguage.EN)
        )
    }

    @Test
    fun `an impossible or partial measured time is shown as is`() {
        for (text in listOf("2026-05-10", "2026-02-30 10:00:00", "2026-05-10 24:30:00", "2026-05-10 10:60:00", "Ei tuvastatud")) {
            assertEquals(text, text, formatMeasuredTime(text, AppLanguage.ET))
        }
    }

    private fun measured(shown: String) = "${AppStrings.get("season.measured", AppLanguage.ET)}$shown"
}
