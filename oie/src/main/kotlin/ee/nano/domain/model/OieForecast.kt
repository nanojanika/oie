package ee.nano.domain.model

import ee.nano.domain.enum.OieForecastRiskLevel
import ee.nano.domain.enum.OieIndicator

data class OieForecastSnapshot(
    val locationId: String,
    val locationName: String,
    val source: String,
    val runId: String?,
    val modelRunAt: String?,
    val generatedAt: String?,
    val updatedAt: String?,
    val expectedNextUpdateAt: String?,
    val staleAfter: String?,
    val hardExpiresAt: String?,
    val validFrom: String?,
    val validTo: String?,
    val isStale: Boolean,
    val staleReason: String?,
    val aggregationMethod: String?,
    val thresholdVersion: String?,
    val disclaimerEt: String?,
    val disclaimerEn: String?,
    val coverageStatus: String?,
    val partial: Boolean,
    val speciesDispositions: Map<String, String>,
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
    val riskLevel: OieForecastRiskLevel,
    val trend: String?,
    val quality: String?,
    val isAvailable: Boolean,
    val disposition: String?,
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
