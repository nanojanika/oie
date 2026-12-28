package ee.nano.data.remote

import ee.nano.domain.enum.PollenForecastLocation
import ee.nano.domain.enum.PollenStation
import ee.nano.testsupport.OHUSEIRE_WIRE_URL
import ee.nano.testsupport.OPEN_METEO_WIRE_URL
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.test.Test
import kotlin.test.assertEquals

class OkHttpQueryEncodingJvmTest {

    private val serviceValues: List<String> = buildList {
        PollenStation.entries.forEach { add(it.stationId) }
        addAll(listOf("01.06.2026,02.06.2026", "08.09.2026,07.10.2026", "01.08.2026,31.08.2026", "25.09.2026,07.10.2026", "01.01.2026,31.12.2026"))
        addAll(listOf(PollenRepository.MEASURED_INDICATORS, "48,49", "48", "*", "POLLEN"))
        PollenForecastLocation.entries.forEach {
            add(it.latitude.toString())
            add(it.longitude.toString())
        }
        addAll(listOf("alder_pollen,birch_pollen,grass_pollen,mugwort_pollen", "cams_europe", "Europe/Tallinn", "unixtime", "4", "14"))
    }

    private val adversarial = listOf(
        "", " ", "a b", "+", "a+b", "~", "*", "ä", "õ", "Õie", "🌳", "%", "%2C", "&", "=", "a=b&c=d", "?", "#", "/", "\\", "\"", "'", "`",
        "{}", "[]", "|", "^", "<>", ":;", "!", "\$", "@", "()", ",", "-_.", "-_.~", "\t", "\n", "\r", "\u0000", "\u007f", "\u0080", "ÿ", "Ā", "€",
        "\uD800", "\uDC00", "a\uD800b", "🌳x", "ÀÿĀ€𐍈"
    )

    @Test
    fun `the encoder is okhttp's addQueryParameter for every value the two services send`() = assertMatchesOkHttp(serviceValues)

    @Test
    fun `the encoder is okhttp's addQueryParameter for adversarial strings`() = assertMatchesOkHttp(adversarial)

    private fun assertMatchesOkHttp(values: List<String>) {
        values.forEach { value ->
            val okHttp = HttpUrl.Builder().scheme("https").host("x").addQueryParameter("q", value).build().encodedQuery!!.removePrefix("q=")

            assertEquals(okHttp, okHttpQueryEncode(value), "value [$value] (UTF-16 ${value.map { it.code.toString(16) }})")
        }
    }

    @Test
    fun `the two wire strings are what okhttp's url builder makes of the two requests`() {
        val ohuseire = OHUSEIRE_BASE_URL.toHttpUrl().newBuilder("api/monitoring/et")!!
            .addQueryParameter("indicators", PollenRepository.MEASURED_INDICATORS)
            .addQueryParameter("range", "01.06.2026,02.06.2026")
            .addQueryParameter("resolution", "*")
            .addQueryParameter("stations", PollenStation.TARTU.stationId)
            .addQueryParameter("type", "POLLEN")
            .build()
        val openMeteo = OPEN_METEO_BASE_URL.toHttpUrl().newBuilder("v1/air-quality")!!
            .addQueryParameter("latitude", PollenForecastLocation.TALLINN.latitude.toString())
            .addQueryParameter("longitude", PollenForecastLocation.TALLINN.longitude.toString())
            .addQueryParameter("hourly", "alder_pollen,birch_pollen,grass_pollen,mugwort_pollen")
            .addQueryParameter("domains", "cams_europe")
            .addQueryParameter("timezone", "Europe/Tallinn")
            .addQueryParameter("timeformat", "unixtime")
            .addQueryParameter("forecast_days", 4.toString())
            .addQueryParameter("past_days", 14.toString())
            .build()

        assertEquals(OHUSEIRE_WIRE_URL, ohuseire.toString())
        assertEquals(OPEN_METEO_WIRE_URL, openMeteo.toString())
    }
}
