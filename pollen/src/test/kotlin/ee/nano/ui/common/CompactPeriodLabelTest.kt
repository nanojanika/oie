package ee.nano.ui.common

import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class CompactPeriodLabelTest {

    @Test
    fun `a missing period keeps the period prefix on the compact chip`() {
        assertEquals("Periood: valimata", compactPeriodLabel(null, AppLanguage.ET))
        assertEquals("Period: not selected", compactPeriodLabel(null, AppLanguage.EN))
    }

    @Test
    fun `a selected period shows only its value`() {
        assertEquals("01.05-14.05", compactPeriodLabel("01.05-14.05", AppLanguage.ET))
    }
}
