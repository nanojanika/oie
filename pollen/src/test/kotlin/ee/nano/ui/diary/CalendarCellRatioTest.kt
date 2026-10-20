package ee.nano.ui.diary

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import ee.nano.ui.common.AppWindow
import ee.nano.ui.common.isWiderThanTall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CalendarCellRatioTest {

    private fun window(widthDp: Int, heightDp: Int) = AppWindow(
        WindowSizeClass.BREAKPOINTS_V2.computeWindowSizeClass(widthDp.toFloat(), heightDp.toFloat()),
        DpSize(widthDp.dp, heightDp.dp)
    )

    @Test
    fun `a short window flattens the cells most, even when it is wider than tall`() {
        assertEquals(SymptomCalendarDefaults.RATIO_COMPACT_HEIGHT, calendarCellRatio(window(800, 400)))
    }

    @Test
    fun `a wide window that is not short flattens the cells`() {
        assertEquals(SymptomCalendarDefaults.RATIO_WIDE, calendarCellRatio(window(900, 600)))
    }

    @Test
    fun `a large tall window keeps the cells square`() {
        assertEquals(SymptomCalendarDefaults.RATIO_LARGE_TALL, calendarCellRatio(window(700, 1000)))
    }

    @Test
    fun `a phone in portrait makes the cells slightly tall`() {
        assertEquals(SymptomCalendarDefaults.RATIO_REGULAR, calendarCellRatio(window(400, 800)))
    }

    @Test
    fun `the 480 dp height and 600 dp width breakpoints and a 1 dp wider window`() {
        assertEquals(SymptomCalendarDefaults.RATIO_COMPACT_HEIGHT, calendarCellRatio(window(400, 479)))
        assertEquals(SymptomCalendarDefaults.RATIO_WIDE, calendarCellRatio(window(481, 480)))
        assertEquals(SymptomCalendarDefaults.RATIO_REGULAR, calendarCellRatio(window(599, 800)))
        assertEquals(SymptomCalendarDefaults.RATIO_LARGE_TALL, calendarCellRatio(window(600, 800)))
        assertEquals(SymptomCalendarDefaults.RATIO_WIDE, calendarCellRatio(window(601, 600)))
    }

    @Test
    fun `a square window is not wider than tall`() {
        assertFalse(window(600, 600).isWiderThanTall)
        assertEquals(SymptomCalendarDefaults.RATIO_LARGE_TALL, calendarCellRatio(window(600, 600)))
    }
}
