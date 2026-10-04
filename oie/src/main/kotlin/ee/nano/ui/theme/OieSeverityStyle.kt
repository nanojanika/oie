package ee.nano.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import ee.nano.domain.enum.OieSeverity

data class OieSeverityStyle(
    val color: Color,
    val badgeColor: Color,
    val badgeIcon: ImageVector?,
    val container: (ColorScheme) -> Color,
    val onContainer: (ColorScheme) -> Color,
    val containerBorder: Color?,
    val a11yKey: String?
)

private val NoneStyle = OieSeverityStyle(
    color = SeverityNone,
    badgeColor = OhuseireGreen,
    badgeIcon = Icons.Filled.ThumbUp,
    container = { it.surfaceContainerLow },
    onContainer = { it.onSurface },
    containerBorder = null,
    a11yKey = null
)

private val LowStyle = OieSeverityStyle(
    color = SeverityLow,
    badgeColor = OhuseireGreen,
    badgeIcon = Icons.Filled.ThumbUp,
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
    badgeIcon = Icons.Filled.ThumbDown,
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
