package ee.nano.domain.enum

import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class NavSectionTest {

    @Test
    fun `forecast nav label is localized`() {
        assertEquals("Õietolmu prognoos", NavSection.OIE_FORECAST.label(AppLanguage.ET))
        assertEquals("Forecast", NavSection.OIE_FORECAST.label(AppLanguage.EN))
    }

    @Test
    fun `forecast section appears last`() {
        val sections = NavSection.values().toList()

        assertEquals(NavSection.OIE, sections[0])
        assertEquals(NavSection.SETTINGS, sections[4])
        assertEquals(NavSection.OIE_FORECAST, sections[3])
    }

    @Test
    fun `existing nav labels remain localized`() {
        assertEquals("Õietolm", NavSection.OIE.label(AppLanguage.ET))
        assertEquals("Oie", NavSection.OIE.label(AppLanguage.EN))
        assertEquals("Päevik", NavSection.DIARY.label(AppLanguage.ET))
        assertEquals("Diary", NavSection.DIARY.label(AppLanguage.EN))
    }
}
