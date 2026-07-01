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
        assertEquals("Open-Meteo/CAMS", snapshot.source)
        assertEquals("forecast-20260621T0800", snapshot.runId)
        assertEquals(listOf("2026-06-21", "2026-06-22"), snapshot.days.map { it.date })
        assertEquals(OieForecastRiskLevel.HIGH, snapshot.days.first().species.first().riskLevel)
        assertEquals("partial", snapshot.coverageStatus)
        assertEquals(listOf("HAZEL"), snapshot.missingSpecies)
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

    @Test
    fun `numeric forecast concentration maps to MVP threshold bands`() {
        val values = listOf(
            0.0 to OieForecastRiskLevel.NONE,
            0.1 to OieForecastRiskLevel.LOW,
            10.0 to OieForecastRiskLevel.LOW,
            10.1 to OieForecastRiskLevel.MODERATE,
            30.0 to OieForecastRiskLevel.MODERATE,
            30.1 to OieForecastRiskLevel.HIGH,
            100.0 to OieForecastRiskLevel.HIGH,
            100.1 to OieForecastRiskLevel.VERY_HIGH
        )

        values.forEach { (value, expected) ->
            assertEquals(expected, OieForecastRiskLevel.fromConcentration(value))
        }
    }

    @Test
    fun `forecast snapshot preserves daily max threshold metadata and disclaimer`() {
        val snapshot = forecastMap(days = listOf(forecastDay("2026-06-21")))
            .toOieForecastSnapshot("tallinn")

        assertEquals("daily_max", snapshot!!.aggregationMethod)
        assertEquals("oie-oie-severity-2026-06", snapshot.thresholdVersion)
        assertEquals(
            "Forecasts are model-based and do not replace measured oie data or medical advice.",
            snapshot.disclaimerEn
        )
    }

    @Test
    fun `unsupported hazel remains visible but unavailable`() {
        val snapshot = forecastMap(
            days = listOf(
                forecastDay(
                    date = "2026-06-21",
                    species = listOf(
                        mapOf(
                            "speciesKey" to "HAZEL",
                            "labelEt" to "Sarapuu",
                            "labelEn" to "Hazel",
                            "value" to null,
                            "severity" to "UNKNOWN",
                            "quality" to "UNKNOWN",
                            "isAvailable" to false,
                            "disposition" to "unavailable",
                            "visibility" to "visible",
                            "unavailableReason" to "source_variable_not_supported"
                        )
                    )
                )
            )
        ).toOieForecastSnapshot("tallinn")

        val hazel = snapshot!!.days.first().species.first()
        assertEquals("HAZEL", hazel.speciesKey)
        assertEquals(false, hazel.isAvailable)
        assertEquals("unavailable", hazel.disposition)
        assertEquals("visible", hazel.visibility)
        assertEquals("source_variable_not_supported", hazel.unavailableReason)
    }

    @Test
    fun `hidden species remain hidden in read model`() {
        val snapshot = forecastMap(
            days = listOf(
                forecastDay(
                    date = "2026-06-21",
                    species = listOf(
                        mapOf(
                            "speciesKey" to "RAGWEED",
                            "labelEt" to "Ambroosia",
                            "labelEn" to "Ragweed",
                            "value" to 12.0,
                            "severity" to "MODERATE",
                            "isAvailable" to true,
                            "disposition" to "hidden",
                            "visibility" to "hidden",
                        )
                    )
                )
            )
        ).toOieForecastSnapshot("tallinn")

        val ragweed = snapshot!!.days.first().species.first()
        assertEquals("hidden", ragweed.visibility)
        assertEquals("hidden", ragweed.disposition)
    }

    private fun forecastMap(days: List<Map<String, Any?>>): Map<String, Any?> = mapOf(
        "source" to "Open-Meteo/CAMS",
        "sourceId" to "open_meteo_cams_oie",
        "runId" to "forecast-20260621T0800",
        "generatedAt" to "2026-06-21T08:00:00Z",
        "updatedAt" to "2026-06-21T08:00:00Z",
        "expectedNextUpdateAt" to "2026-06-22T08:00:00Z",
        "staleAfter" to "2026-06-22T14:00:00Z",
        "hardExpiresAt" to "2026-06-23T08:00:00Z",
        "validFrom" to "2026-06-21T00:00:00Z",
        "validTo" to "2026-06-23T00:00:00Z",
        "isStale" to false,
        "location" to mapOf(
            "locationId" to "tallinn",
            "displayName" to "Tallinn"
        ),
        "days" to days,
        "coverageStatus" to "partial",
        "partial" to true,
        "speciesDispositions" to mapOf("BIRCH" to "available", "HAZEL" to "unavailable"),
        "missingSpecies" to listOf("HAZEL"),
        "failedSpecies" to emptyList<String>(),
        "failedLocations" to emptyList<String>(),
        "aggregationMethod" to "daily_max",
        "thresholdVersion" to "oie-oie-severity-2026-06",
        "disclaimer" to mapOf(
            "et" to "Prognoos põhineb mudelandmetel ega asenda mõõdetud õietolmuandmeid ega meditsiinilist nõu.",
            "en" to "Forecasts are model-based and do not replace measured oie data or medical advice."
        )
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
                "disposition" to "available",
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
