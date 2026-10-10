package ee.nano.data.remote

import ee.nano.di.apiJson
import ee.nano.domain.model.OieMeasurement
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class OieMeasurementDtoTest {

    @Test
    fun `an ohuseire row decodes with the app's api json, unknown keys and a null id included, and maps to a measured row`() {
        val body = """
            [
              {"id": 812, "measured": "2026-10-01 01:00:00", "value": "3", "station": 23, "indicator": 48, "unit": "tk/m3"},
              {"id": null, "measured": "2026-08-01 01:00:00", "value": "0", "station": 23, "indicator": 44}
            ]
        """.trimIndent()

        val rows = apiJson.decodeFromString<List<OieMeasurementDto>>(body).map { it.toDomain() }

        assertEquals(
            listOf(
                OieMeasurement(id = 812, measured = "2026-10-01 01:00:00", value = "3", station = 23, indicator = 48),
                OieMeasurement(id = null, measured = "2026-08-01 01:00:00", value = "0", station = 23, indicator = 44)
            ),
            rows
        )
        assertFalse(rows.any { it.isForecast })
    }

    @Test
    fun `the domain model is not a wire type`() {
        val source = repoFile("oie/src/main/kotlin/ee/nano/domain/model/OieMeasurement.kt").readText()

        assertFalse("kotlinx.serialization" in source)
        assertFalse("@Serializable" in source)
    }
}
