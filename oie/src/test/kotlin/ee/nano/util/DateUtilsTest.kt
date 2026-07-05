package ee.nano.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class DateUtilsTest {

    @Test
    fun `parseIsoUtcInstant accepts milliseconds from backend timestamps`() {
        val parsed = DateUtils.parseIsoUtcInstant("2026-07-04T11:17:30.489Z")

        assertNotNull(parsed)
        val utcFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        assertEquals("2026-07-04 11:17:30.489", utcFormat.format(parsed!!))
    }

    @Test
    fun `formatIsoInstantToLocalDisplay uses Estonian card date-time shape`() {
        val previousTimeZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Tallinn"))

            assertEquals(
                "04.07.2026, 14:17",
                DateUtils.formatIsoInstantToLocalDisplay("2026-07-04T11:17:30.489Z", AppLanguage.ET)
            )
        } finally {
            TimeZone.setDefault(previousTimeZone)
        }
    }

    @Test
    fun `nextDay accepts full timestamps`() {
        assertEquals("2026-07-03", DateUtils.nextDay("2026-07-02 01:00:00"))
    }
}
