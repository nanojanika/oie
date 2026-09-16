package ee.nano.domain.enum

import ee.nano.util.AppLanguage
import ee.nano.ui.theme.*

import androidx.compose.ui.graphics.Color

enum class OieSeverity(
    val labelEt: String,
    val labelEn: String,
    val color: Color,
    val fraction: Float
) {
    NONE("Ei tuvastatud", "Not detected", SeverityNone, 0.02f),
    LOW("Madal",          "Low",          SeverityLow, 0.25f),
    MODERATE("Mõõdukas",  "Moderate",     SeverityModerate, 0.50f),
    HIGH("Kõrge",         "High",         SeverityHigh, 0.75f),
    VERY_HIGH("Väga kõrge", "Very high",  SeverityVeryHigh, 1.00f);

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt

    companion object {
        fun fromMeasured(value: String, indicator: OieIndicator?): OieSeverity {
            val v = value.toFloatOrNull() ?: return NONE
            if (v <= 0f) return NONE
            if (indicator == null) {
                return when {
                    v <= 10f -> LOW
                    v <= 14f -> MODERATE
                    v <= 30f -> HIGH
                    else -> VERY_HIGH
                }
            }
            val (lowMod, modHigh) = indicator.getThresholds()
            return when {
                v < lowMod -> LOW
                v <= modHigh -> MODERATE
                else -> HIGH
            }
        }

        fun fromForecast(value: String): OieSeverity {
            val v = value.toFloatOrNull() ?: return NONE
            return when {
                v <= 0f -> NONE
                v <= 10f -> LOW
                v <= 30f -> MODERATE
                v <= 100f -> HIGH
                else -> VERY_HIGH
            }
        }

        fun fromValue(value: String): OieSeverity {
            return fromForecast(value)
        }
    }
}
