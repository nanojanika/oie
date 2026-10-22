package ee.nano.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import ee.nano.domain.enum.PollenSeverity
import ee.nano.shared.generated.resources.Res
import ee.nano.shared.generated.resources.ic_thumb_down
import ee.nano.shared.generated.resources.ic_thumb_up
import org.jetbrains.compose.resources.DrawableResource

data class PollenSeverityStyle(
    val color: Color,
    val badgeColor: Color,
    val badgeIcon: DrawableResource?,
    val container: (ColorScheme) -> Color,
    val onContainer: (ColorScheme) -> Color,
    val containerBorder: Color?,
    val a11yKey: String?
)

private val NoneStyle = PollenSeverityStyle(
    color = SeverityNone,
    badgeColor = OhuseireGreen,
    badgeIcon = Res.drawable.ic_thumb_up,
    container = { it.surfaceContainerLow },
    onContainer = { it.onSurface },
    containerBorder = null,
    a11yKey = null
)

private val LowStyle = PollenSeverityStyle(
    color = SeverityLow,
    badgeColor = OhuseireGreen,
    badgeIcon = Res.drawable.ic_thumb_up,
    container = { it.primaryContainer },
    onContainer = { it.onPrimaryContainer },
    containerBorder = SeverityLow,
    a11yKey = "calendar.legend.pollen_low"
)

private val ModerateStyle = PollenSeverityStyle(
    color = SeverityModerate,
    badgeColor = OhuseireYellow,
    badgeIcon = null,
    container = { it.secondaryContainer },
    onContainer = { it.onSecondaryContainer },
    containerBorder = null,
    a11yKey = "calendar.legend.pollen_mod"
)

private val HighStyle = PollenSeverityStyle(
    color = SeverityHigh,
    badgeColor = OhuseireRed,
    badgeIcon = Res.drawable.ic_thumb_down,
    container = { it.errorContainer },
    onContainer = { it.onErrorContainer },
    containerBorder = null,
    a11yKey = "calendar.legend.pollen_high"
)

val PollenSeverity.style: PollenSeverityStyle
    get() = when (this) {
        PollenSeverity.NONE -> NoneStyle
        PollenSeverity.LOW -> LowStyle
        PollenSeverity.MODERATE -> ModerateStyle
        PollenSeverity.HIGH -> HighStyle
    }

val PollenSeverity.color: Color get() = style.color

private const val NONE_TEXT_LIGHT     = 0xFF565656
private const val LOW_TEXT_LIGHT      = 0xFF29622C
private const val MODERATE_TEXT_LIGHT = 0xFF7A4C03
private const val HIGH_TEXT_LIGHT     = 0xFF983600
private const val NONE_TEXT_DARK      = 0xFFB6B6B6
private const val LOW_TEXT_DARK       = 0xFF7BC87E
private const val HIGH_TEXT_DARK      = 0xFFFF9E69

fun PollenSeverity.textColor(scheme: ColorScheme): Color {
    val dark = scheme.isDark
    return when (this) {
        PollenSeverity.NONE -> Color(if (dark) NONE_TEXT_DARK else NONE_TEXT_LIGHT)
        PollenSeverity.LOW -> Color(if (dark) LOW_TEXT_DARK else LOW_TEXT_LIGHT)
        PollenSeverity.MODERATE -> if (dark) SeverityModerate else Color(MODERATE_TEXT_LIGHT)
        PollenSeverity.HIGH -> Color(if (dark) HIGH_TEXT_DARK else HIGH_TEXT_LIGHT)
    }
}

internal object SeverityTints {
    const val Badge = 0.13f
    const val Chip = 0.12f
    const val ValueTile = 0.55f
    const val ComparisonCard = 0.40f
    const val Banner = 0.50f
    const val ForecastRow = 0.20f
    const val EvenRow = 0.35f
    const val FeelingRow = 0.20f
    const val MarkedRow = 0.08f
}

fun PollenSeverity.levelMark(): String = when (this) {
    PollenSeverity.NONE -> ""
    PollenSeverity.LOW -> "●"
    PollenSeverity.MODERATE -> "●●"
    PollenSeverity.HIGH -> "●●●"
}
