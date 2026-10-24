package ee.nano.ui.forecast

import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class ForecastBannerDateLineTest {

    @Test
    fun `with an Õietolm date the banner shows the latest measured data`() {
        assertEquals("Viimased mõõdetud andmed: 10.05.2026", forecastBannerDateLine("2026-05-10", "2026-05-14", AppLanguage.ET))
        assertEquals("Latest measured data: 10.05.2026", forecastBannerDateLine("2026-05-10", "2026-05-14", AppLanguage.EN))
    }

    @Test
    fun `without an Õietolm date the fetch date is named a model forecast`() {
        assertEquals(
            "CAMS-i mudelprognoos, laaditud 14.05.2026; ei põhine ohuseire.ee mõõtmistel.",
            forecastBannerDateLine(null, "2026-05-14", AppLanguage.ET)
        )
        assertEquals(
            "CAMS model forecast, fetched 14.05.2026; not based on ohuseire.ee measurements.",
            forecastBannerDateLine(null, "2026-05-14", AppLanguage.EN)
        )
    }

    @Test
    fun `without any date the banner says model forecast only`() {
        assertEquals("CAMS-i mudelprognoos, ei põhine ohuseire.ee mõõtmistel.", forecastBannerDateLine(null, null, AppLanguage.ET))
        assertEquals("CAMS model forecast, not based on ohuseire.ee measurements.", forecastBannerDateLine(null, null, AppLanguage.EN))
    }

    @Test
    fun `a blank or unreadable date counts as none`() {
        assertEquals(
            "CAMS-i mudelprognoos, laaditud 14.05.2026; ei põhine ohuseire.ee mõõtmistel.",
            forecastBannerDateLine("  ", "2026-05-14T08:00:00Z", AppLanguage.ET)
        )
        assertEquals(
            "CAMS-i mudelprognoos, laaditud 14.05.2026; ei põhine ohuseire.ee mõõtmistel.",
            forecastBannerDateLine("2026-13-40", "2026-05-14", AppLanguage.ET)
        )
        assertEquals("CAMS model forecast, not based on ohuseire.ee measurements.", forecastBannerDateLine("", "not a date", AppLanguage.EN))
    }
}
