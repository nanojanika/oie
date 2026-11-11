package ee.nano.domain.enum

import ee.nano.util.AppLanguage
import kotlin.test.Test
import kotlin.test.assertEquals

class NavSectionTest {

    @Test
    fun `forecast nav label is localized`() {
        assertEquals("Prognoos", NavSection.POLLEN_FORECAST.label(AppLanguage.ET))
        assertEquals("Forecast", NavSection.POLLEN_FORECAST.label(AppLanguage.EN))
    }

    @Test
    fun `sections keep their order with forecast just before settings`() {
        assertEquals(
            listOf(NavSection.POLLEN, NavSection.DIARY, NavSection.ANALYSIS, NavSection.POLLEN_FORECAST, NavSection.SETTINGS),
            NavSection.entries.toList(),
        )
    }

    @Test
    fun `existing nav labels remain localized`() {
        assertEquals("Õietolm", NavSection.POLLEN.label(AppLanguage.ET))
        assertEquals("Pollen", NavSection.POLLEN.label(AppLanguage.EN))
        assertEquals("Päevik", NavSection.DIARY.label(AppLanguage.ET))
        assertEquals("Diary", NavSection.DIARY.label(AppLanguage.EN))
    }
}
