package ee.nano.domain.enum

enum class OieForecastRiskLevel(val labelKey: String) {
    NONE("forecast.risk.none"),
    LOW("forecast.risk.low"),
    MODERATE("forecast.risk.moderate"),
    HIGH("forecast.risk.high"),
    VERY_HIGH("forecast.risk.very_high"),
    UNKNOWN("forecast.risk.unknown");

    companion object {
        fun fromSeverityName(value: String?): OieForecastRiskLevel =
            entries.firstOrNull { it.name == value?.uppercase() } ?: UNKNOWN

        fun fromConcentration(value: Any?): OieForecastRiskLevel {
            val numeric = when (value) {
                is Number -> value.toDouble()
                is String -> value.toDoubleOrNull()
                else -> null
            } ?: return UNKNOWN

            return when {
                numeric <= 0.0 -> NONE
                numeric <= 10.0 -> LOW
                numeric <= 30.0 -> MODERATE
                numeric <= 100.0 -> HIGH
                else -> VERY_HIGH
            }
        }
    }
}
