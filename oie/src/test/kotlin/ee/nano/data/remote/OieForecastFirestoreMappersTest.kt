package ee.nano.data.remote

import ee.nano.domain.enum.OieForecastRiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class OieForecastFirestoreMappersTest {

    @Test
    fun `snapshot mapper parses valid forecast and sorts days`() {
        val snapshot = forecastMap(
            days = listOf(
                forecastDay("2026-06-22"),
                forecastDay("2026-06-21")
            )
        ).toOieForecastSnapshot("tallinn")

        assertNotNull(snapshot)
        snapshot!!
        assertEquals("tallinn", snapshot.locationId)
        assertEquals("Tallinn", snapshot.locationName)
        assertEquals("SILAM", snapshot.source)
        assertEquals(listOf("2026-06-21", "2026-06-22"), snapshot.days.map { it.date })
        assertEquals(OieForecastRiskLevel.HIGH, snapshot.days.first().species.first().riskLevel)
    }

    @Test
    fun `missing or unparsable forecast value maps to unknown when severity is absent`() {
        val snapshot = forecastMap(
            days = listOf(
                forecastDay(
                    date = "2026-06-21",
                    species = listOf(
                        mapOf(
                            "speciesKey" to "BIRCH",
                            "labelEt" to "Kask",
                            "labelEn" to "Birch",
                            "value" to "not-a-number",
                            "isAvailable" to false,
                            "visibility" to "visible"
                        )
                    )
                )
            )
        ).toOieForecastSnapshot("tallinn")

        assertEquals(OieForecastRiskLevel.UNKNOWN, snapshot!!.days.first().species.first().riskLevel)
    }

    private fun forecastMap(days: List<Map<String, Any?>>): Map<String, Any?> = mapOf(
        "source" to "SILAM",
        "generatedAt" to "2026-06-21T08:00:00Z",
        "validFrom" to "2026-06-21T00:00:00Z",
        "validTo" to "2026-06-23T00:00:00Z",
        "isStale" to false,
        "location" to mapOf(
            "locationId" to "tallinn",
            "displayName" to "Tallinn"
        ),
        "days" to days,
        "aggregationMethod" to "daily_max",
        "thresholdVersion" to "oie-oie-severity-2026-06"
    )

    private fun forecastDay(
        date: String,
        species: List<Map<String, Any?>> = listOf(
            mapOf(
                "speciesKey" to "BIRCH",
                "labelEt" to "Kask",
                "labelEn" to "Birch",
                "value" to 42.0,
                "unit" to "grains/m3",
                "severity" to "HIGH",
                "isAvailable" to true,
                "visibility" to "visible"
            )
        )
    ): Map<String, Any?> = mapOf(
        "date" to date,
        "validFrom" to "${date}T00:00:00Z",
        "validTo" to "${date}T23:59:59Z",
        "species" to species
    )
}
