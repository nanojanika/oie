package ee.ohuseire.oie

import androidx.compose.ui.graphics.Color

enum class OieSeverity(
    val labelEt: String,
    val color: Color,
    val fraction: Float
) {
    NONE("Ei tuvastatud", SeverityNone, 0.02f),
    LOW("Madal", SeverityLow, 0.25f),
    MODERATE("Mõõdukas", SeverityModerate, 0.50f),
    HIGH("Kõrge", SeverityHigh, 0.75f),
    VERY_HIGH("Väga kõrge", SeverityVeryHigh, 1.00f);

    companion object {
        fun fromValue(value: String): OieSeverity {
            val v = value.toFloatOrNull() ?: return NONE
            return when {
                v <= 0f  -> NONE
                v <= 10f -> LOW
                v <= 30f -> MODERATE
                v <= 100f -> HIGH
                else     -> VERY_HIGH
            }
        }
    }
}
