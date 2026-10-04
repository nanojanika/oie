package ee.nano.domain.enum

import ee.nano.util.AppLanguage

enum class OieSeverity(
    val labelEt: String,
    val labelEn: String,
    val fraction: Float
) {
    NONE("Ei tuvastatud", "Not detected", 0.02f),
    LOW("Madal",          "Low",          0.25f),
    MODERATE("Mõõdukas",  "Moderate",     0.50f),
    HIGH("Kõrge",         "High",         0.75f);

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.EN) labelEn else labelEt

    companion object {
        val GENERIC_THRESHOLDS = 10f to 100f

        fun fromMeasured(value: String, indicator: OieIndicator?): OieSeverity {
            val v = value.toFloatOrNull() ?: return NONE
            if (v.isNaN() || v <= 0f) return NONE
            val (lowMod, modHigh) = indicator?.getThresholds() ?: GENERIC_THRESHOLDS
            return when {
                v < lowMod -> LOW
                v <= modHigh -> MODERATE
                else -> HIGH
            }
        }

        fun fromForecast(value: String, indicator: OieIndicator? = null): OieSeverity =
            fromMeasured(value, indicator)
    }
}
