package ee.nano.domain.enum

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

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
