package ee.nano.domain.model

import ee.nano.domain.enum.ForecastDisposition
import ee.nano.domain.enum.OieIndicator

const val FORECAST_PAST_DAYS = 14

val FORECAST_INDICATORS: Set<OieIndicator> =
    setOf(OieIndicator.ALDER, OieIndicator.BIRCH, OieIndicator.GRASS, OieIndicator.MUGWORT)

data class OieForecastSnapshot(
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
    val days: List<OieForecastDay>
)

data class OieForecastDay(
    val date: String,
    val validFrom: String?,
    val validTo: String?,
    val species: List<OieForecastSpecies>
)

data class OieForecastSpecies(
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
