package ee.nano.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

val Typography.labelExtraSmall: TextStyle get() = labelSmall.copy(fontSize = 10.sp)

val Typography.labelTiny: TextStyle get() = labelSmall.copy(fontSize = 9.sp)

val Typography.bodyExtraSmall: TextStyle get() = bodySmall.copy(fontSize = 10.sp)

val Typography.bodyFinePrint: TextStyle get() = bodySmall.copy(fontSize = 11.sp, lineHeight = 14.sp)

val Typography.measurementValue: TextStyle get() = displaySmall.copy(fontWeight = FontWeight.Bold, lineHeight = 40.sp)

val Typography.cellCount: TextStyle get() = bodyLarge.copy(fontSize = 7.sp)

val Typography.pairingCode: TextStyle get() = headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 4.sp)

val Typography.feelingBadgeDigit: TextStyle
    get() = TextStyle(
        fontSize        = ChartTextSize.BadgeDigit,
        lineHeight      = ChartTextSize.BadgeDigit,
        fontWeight      = FontWeight.Bold,
        platformStyle   = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)
    )

val Typography.navLabel: TextStyle get() = labelSmall.copy(fontSize = NavLabelSize.Max, lineHeight = 13.sp)

object NavLabelSize {
    val Max  = 10.sp
    val Min  = 8.sp
    val Step = 0.5.sp
    val TightLetterSpacing = 0.sp
}

object EmojiSize {
    val CellMedication = 7.sp
    val Cell = 8.sp
    val CellLarge = 9.sp
    val Legend = 10.sp
    val Chip = 12.sp
    val SpeciesChip = 13.sp
    val Inline = 14.sp
    val Body = 16.sp
    val Row = 18.sp
    val Control = 20.sp
    val Card = 22.sp
    val AvatarSmall = 24.sp
    val AvatarPicker = 26.sp
    val Avatar = 28.sp
    val Display = 32.sp
    val EmptyState = 36.sp
    val Hero = 48.sp
    val Splash = 64.sp
}

object ChartTextSize {
    val AxisLabel = 10.sp
    val AxisLabelLarge = 12.sp
    val ValueLabel = 9.sp
    val ValueLabelLarge = 11.sp
    val MarkedDayIcon = 12.sp
    val StackIcon = 11.sp
    val RowIcon = 10.sp
    val BadgeDigit = 9.sp
    val BadgeDiameter = 16.sp
}
