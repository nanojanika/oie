package ee.nano.data.remote

import ee.nano.domain.enum.PollenForecastLocation
import ee.nano.domain.enum.PollenStation
import kotlin.test.Test
import kotlin.test.assertEquals

class OkHttpQueryEncodingTest {

    @Test
    fun `the services' values encode as okhttp did - a comma and a slash percent-encoded - a star and a dot literal`() {
        assertEquals("44%2C47%2C48%2C49%2C51%2C57%2C59%2C62", okHttpQueryEncode(PollenRepository.MEASURED_INDICATORS))
        assertEquals("01.06.2026%2C02.06.2026", okHttpQueryEncode("01.06.2026,02.06.2026"))
        assertEquals("*", okHttpQueryEncode("*"))
        assertEquals("25", okHttpQueryEncode(PollenStation.TARTU.stationId))
        assertEquals("POLLEN", okHttpQueryEncode("POLLEN"))
        assertEquals("59.437", okHttpQueryEncode(PollenForecastLocation.TALLINN.latitude.toString()))
        assertEquals("24.7536", okHttpQueryEncode(PollenForecastLocation.TALLINN.longitude.toString()))
        assertEquals("alder_pollen%2Cbirch_pollen%2Cgrass_pollen%2Cmugwort_pollen", okHttpQueryEncode("alder_pollen,birch_pollen,grass_pollen,mugwort_pollen"))
        assertEquals("cams_europe", okHttpQueryEncode("cams_europe"))
        assertEquals("Europe%2FTallinn", okHttpQueryEncode("Europe/Tallinn"))
        assertEquals("unixtime", okHttpQueryEncode("unixtime"))
        assertEquals("14", okHttpQueryEncode("14"))
    }

    @Test
    fun `the query component encode set - percent - plus - controls and every non-ascii code point are percent-encoded in uppercase utf-8`() {
        mapOf(
            " " to "%20", "!" to "%21", "\"" to "%22", "#" to "%23", "\$" to "%24", "&" to "%26", "'" to "%27", "(" to "%28", ")" to "%29",
            "," to "%2C", "/" to "%2F", ":" to "%3A", ";" to "%3B", "<" to "%3C", "=" to "%3D", ">" to "%3E", "?" to "%3F", "@" to "%40",
            "[" to "%5B", "]" to "%5D", "\\" to "%5C", "^" to "%5E", "`" to "%60", "{" to "%7B", "|" to "%7C", "}" to "%7D", "~" to "%7E",
            "%" to "%25", "%2C" to "%252C", "+" to "%2B", "a+b" to "a%2Bb", "\t" to "%09", "\n" to "%0A", "\u0000" to "%00", "\u007f" to "%7F",
            "ä" to "%C3%A4", "õ" to "%C3%B5", "Õie" to "%C3%95ie", "\u0080" to "%C2%80", "ÿ" to "%C3%BF", "Ā" to "%C4%80", "€" to "%E2%82%AC",
            "🌳" to "%F0%9F%8C%B3", "\uD800" to "%3F", "\uDC00" to "%3F", "a\uD800b" to "a%3Fb", "🌳x" to "%F0%9F%8C%B3x"
        ).forEach { (value, encoded) -> assertEquals(encoded, okHttpQueryEncode(value), "[$value]") }
    }

    @Test
    fun `letters - digits - minus - underscore - dot and star are copied`() {
        val literal = "ABCXYZabcxyz0123456789-_.*"
        assertEquals(literal, okHttpQueryEncode(literal))
        assertEquals("", okHttpQueryEncode(""))
    }
}
