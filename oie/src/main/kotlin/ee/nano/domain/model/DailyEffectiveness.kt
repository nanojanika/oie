package ee.nano.domain.model

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity

data class DailyEffectiveness(
    val date: String,
    val dominantOie: OieIndicator?,
    val oieSeverity: OieSeverity,
    val hasSymptoms: Boolean,
    val symptoms: List<String>,
    val takenMedication: Boolean,
    val medications: List<String>,
    val oieMeasurements: Map<OieIndicator, Float> = emptyMap()
)
