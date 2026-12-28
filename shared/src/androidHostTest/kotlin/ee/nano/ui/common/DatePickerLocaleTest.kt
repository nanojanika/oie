package ee.nano.ui.common

import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.DateFormat
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.Month
import java.time.chrono.Chronology
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields

class DatePickerLocaleTest {

    private fun inputPattern(localePattern: String): String =
        localePattern
            .replace(Regex("[^dMy/\\-.]"), "")
            .replace(Regex("d{1,2}"), "dd")
            .replace(Regex("M{1,2}"), "MM")
            .replace(Regex("y{1,4}"), "yyyy")
            .replace("My", "M/y")
            .removeSuffix(".")

    private fun javaTimePattern(lang: AppLanguage): String {
        val locale = datePickerLocale(lang)
        return inputPattern(
            DateTimeFormatterBuilder.getLocalizedDateTimePattern(
                FormatStyle.SHORT,
                null,
                Chronology.ofLocale(locale),
                locale
            )
        )
    }

    private fun legacyPattern(lang: AppLanguage): String =
        inputPattern(
            (DateFormat.getDateInstance(DateFormat.SHORT, datePickerLocale(lang)) as SimpleDateFormat).toPattern()
        )

    @Test
    fun `english picker input is day-first`() {
        assertEquals("dd/MM/yyyy", javaTimePattern(AppLanguage.EN))
        assertEquals("dd/MM/yyyy", legacyPattern(AppLanguage.EN))
    }

    @Test
    fun `english picker keeps english month and weekday names`() {
        val locale = datePickerLocale(AppLanguage.EN)
        assertEquals("March", Month.MARCH.getDisplayName(TextStyle.FULL, locale))
        assertEquals("March", DateFormatSymbols(locale).months[2])
        assertEquals("Monday", DayOfWeek.MONDAY.getDisplayName(TextStyle.FULL, locale))
    }

    @Test
    fun `english picker weeks start on monday like the app calendars`() {
        assertEquals(DayOfWeek.MONDAY, WeekFields.of(datePickerLocale(AppLanguage.EN)).firstDayOfWeek)
    }

    @Test
    fun `estonian picker input stays dotted day-first`() {
        assertEquals("dd.MM.yyyy", javaTimePattern(AppLanguage.ET))
        assertEquals("dd.MM.yyyy", legacyPattern(AppLanguage.ET))
    }
}
