package ee.nano.data.remote

import ee.nano.domain.model.PollenMeasurement
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PollenMeasurementDtoTest {

    @Test
    fun `an ohuseire row decodes with the app's api json, unknown keys and a null id included, and maps to a measured row`() {
        val body = """
            [
              {"id": 812, "measured": "2026-10-01 01:00:00", "value": "3", "station": 23, "indicator": 48, "unit": "tk/m3"},
              {"id": null, "measured": "2026-08-01 01:00:00", "value": "0", "station": 23, "indicator": 44}
            ]
        """.trimIndent()

        val rows = AppJson.decodeFromString<List<PollenMeasurementDto>>(body).mapNotNull { it.toDomain() }

        assertEquals(
            listOf(
                PollenMeasurement(id = 812, measured = "2026-10-01 01:00:00", value = "3", station = 23, indicator = 48),
                PollenMeasurement(id = null, measured = "2026-08-01 01:00:00", value = "0", station = 23, indicator = 44)
            ),
            rows
        )
        assertFalse(rows.any { it.isForecast })
    }

    @Test
    fun `the value and the day are parsed once at the edge`() {
        fun dto(measured: String, value: String) = PollenMeasurementDto(id = 1, measured = measured, value = value, station = 23, indicator = 44)

        val reading = requireNotNull(dto("2026-10-01 01:00:00", "12").toDomain())
        assertEquals("2026-10-01", reading.date)
        assertEquals(12f, reading.concentration)
        assertEquals(1.5f, dto("2026-10-01 01:00:00", "1,5").toDomain()?.concentration)
        assertEquals(0f, dto("2026-10-01 01:00:00", "0").toDomain()?.concentration)
    }

    @Test
    fun `a value that is no number keeps its row, with no concentration`() {
        listOf("Ei tuvastatud", "", " ", "NaN", "Infinity", "abc").forEach { value ->
            val row = PollenMeasurementDto(id = 1, measured = "2026-10-01 01:00:00", value = value, station = 23, indicator = 44).toDomain()
            assertEquals("kept: '$value'", value, row?.value)
            assertNull("no number: '$value'", row?.concentration)
        }
    }

    @Test
    fun `a row whose measured time has no real iso day is dropped at the edge`() {
        listOf("", "garbage", "01.10.2026 01:00:00", "2026-13-01 01:00:00", "2026-02-30 01:00:00", "2026-1-01").forEach { measured ->
            val row = PollenMeasurementDto(id = 1, measured = measured, value = "5", station = 23, indicator = 44).toDomain()
            assertNull("dropped: '$measured'", row)
        }
        assertEquals("2026-06-21", PollenMeasurementDto(measured = "2026-06-21T08:00:00Z", value = "5", station = 23, indicator = 44).toDomain()?.date)
    }

    @Test
    fun `the domain model is not a wire type`() {
        val source = repoFile("pollen/src/main/kotlin/ee/nano/domain/model/PollenMeasurement.kt").readText()

        assertFalse("kotlinx.serialization" in source)
        assertFalse("@Serializable" in source)
    }
}
