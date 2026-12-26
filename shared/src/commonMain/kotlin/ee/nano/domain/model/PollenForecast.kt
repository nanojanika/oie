package ee.nano.domain.model

import ee.nano.domain.enum.ForecastDisposition
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenIndicator.ALDER
import ee.nano.domain.enum.PollenIndicator.BIRCH
import ee.nano.domain.enum.PollenIndicator.GRASS
import ee.nano.domain.enum.PollenIndicator.MUGWORT

const val FORECAST_PAST_DAYS = 14

val FORECAST_INDICATORS: Set<PollenIndicator> =
    setOf(ALDER, BIRCH, GRASS, MUGWORT)

data class PollenForecastSnapshot(
    val locationId: String,
    val locationName: String,
    val source: String,
    val runId: String?,
    val modelRunAt: String?,
    val validFrom: String?,
    val validTo: String?,
    val aggregationMethod: String?,
    val thresholdVersion: String?,
    val coverageStatus: String?,
    val partial: Boolean,
    val speciesDispositions: Map<String, ForecastDisposition>,
    val missingSpecies: List<String>,
    val failedSpecies: List<String>,
    val failedLocations: List<String>,
    val days: List<PollenForecastDay>
)

data class PollenForecastDay(
    val date: String,
    val validFrom: String?,
    val validTo: String?,
    val species: List<PollenForecastSpecies>
)

data class PollenForecastSpecies(
    val speciesKey: String,
    val labelEt: String,
    val labelEn: String,
    val value: Double?,
    val unit: String?,
    val trend: String?,
    val quality: String?,
    val isAvailable: Boolean,
    val disposition: ForecastDisposition?,
    val visibility: String,
    val forecastLabel: String?,
    val unavailableReason: String? = null
) {
    fun icon(): String = when (speciesKey.uppercase()) {
        "ALDER"      -> "🍂"
        "HAZEL"      -> "🌰"
        "BIRCH"      -> "🌳"
        "GRASS"      -> "🌾"
        "MUGWORT"    -> "🌱"
        "GOOSEFOOT"  -> "🌿"
        "ALTERNARIA" -> "🍄"
        "JUNIPER"    -> "🌲"
        else         -> "🌿"
    }
}
