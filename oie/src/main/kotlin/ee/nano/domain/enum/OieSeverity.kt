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
        val GENERIC_THRESHOLDS = Thresholds(low = 10f, high = 100f)

        fun fromMeasured(value: Float?, indicator: OieIndicator?): OieSeverity {
            if (value == null || value.isNaN() || value <= 0f) return NONE
            val thresholds = indicator?.getThresholds() ?: GENERIC_THRESHOLDS
            return when {
                value < thresholds.low -> LOW
                value <= thresholds.high -> MODERATE
                else -> HIGH
            }
        }

        fun fromForecast(value: Float, indicator: OieIndicator? = null): OieSeverity =
            fromMeasured(value, indicator)

        fun fromDayTotal(shownTotal: Int): OieSeverity = fromMeasured(shownTotal.toFloat(), null)
    }
}
