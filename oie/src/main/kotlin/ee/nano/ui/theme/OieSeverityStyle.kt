package ee.nano.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import ee.nano.R
import ee.nano.domain.enum.OieSeverity

data class OieSeverityStyle(
    val color: Color,
    val badgeColor: Color,
    @param:DrawableRes val badgeIcon: Int?,
    val container: (ColorScheme) -> Color,
    val onContainer: (ColorScheme) -> Color,
    val containerBorder: Color?,
    val a11yKey: String?
)

private val NoneStyle = OieSeverityStyle(
    color = SeverityNone,
    badgeColor = OhuseireGreen,
    badgeIcon = R.drawable.ic_thumb_up,
    container = { it.surfaceContainerLow },
    onContainer = { it.onSurface },
    containerBorder = null,
    a11yKey = null
)

private val LowStyle = OieSeverityStyle(
    color = SeverityLow,
    badgeColor = OhuseireGreen,
    badgeIcon = R.drawable.ic_thumb_up,
    container = { it.primaryContainer },
    onContainer = { it.onPrimaryContainer },
    containerBorder = SeverityLow,
    a11yKey = "calendar.legend.oie_low"
)

private val ModerateStyle = OieSeverityStyle(
    color = SeverityModerate,
    badgeColor = OhuseireYellow,
    badgeIcon = null,
    container = { it.secondaryContainer },
    onContainer = { it.onSecondaryContainer },
    containerBorder = null,
    a11yKey = "calendar.legend.oie_mod"
)

private val HighStyle = OieSeverityStyle(
    color = SeverityHigh,
    badgeColor = OhuseireRed,
    badgeIcon = R.drawable.ic_thumb_down,
    container = { it.errorContainer },
    onContainer = { it.onErrorContainer },
    containerBorder = null,
    a11yKey = "calendar.legend.oie_high"
)

val OieSeverity.style: OieSeverityStyle
    get() = when (this) {
        OieSeverity.NONE -> NoneStyle
        OieSeverity.LOW -> LowStyle
        OieSeverity.MODERATE -> ModerateStyle
        OieSeverity.HIGH -> HighStyle
    }

val OieSeverity.color: Color get() = style.color
