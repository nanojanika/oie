package ee.nano.ui.theme



import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val Green10 = Color(0xFF00210C)
val Green20 = Color(0xFF003918)
val Green30 = Color(0xFF005226)
val Green40 = Color(0xFF1B6E35)
val Green80 = Color(0xFF7FDB97)
val Green90 = Color(0xFF9CF7B0)
val Green95 = Color(0xFFC6FFD1)
val Green99 = Color(0xFFF4FFF4)

val Amber10 = Color(0xFF2A1700)
val Amber20 = Color(0xFF472B00)
val Amber30 = Color(0xFF664200)
val Amber40 = Color(0xFF875A00)
val Amber80 = Color(0xFFFFBA44)
val Amber90 = Color(0xFFFFDEA0)

val NeutralGreen10 = Color(0xFF1A1C18)
val NeutralGreen20 = Color(0xFF2F3127)
val NeutralGreen90 = Color(0xFFE4E3D8)
val NeutralGreen95 = Color(0xFFF2F1E6)
val NeutralGreen99 = Color(0xFFF9FAF2)

val NeutralGreen97  = Color(0xFFF7F7ED)
val NeutralGreen92  = Color(0xFFECEBE0)
val NeutralGreen87  = Color(0xFFDAD9CE)
val NeutralVariant80 = Color(0xFFC5C8B9)

val Magenta10 = Color(0xFF4A0E2B)
val Magenta40 = Color(0xFFAD1457)
val Magenta90 = Color(0xFFF8BBD0)

val Red10 = Color(0xFF410002)
val Red90 = Color(0xFFFFDAD6)

val MedicationBlue   = Color(0xFF42A5F5)
val MedicationTeal   = Color(0xFF26A69A)
val MedicationPurple = Color(0xFF7E57C2)
val MedicationAmber  = Color(0xFFFFA726)
val MedicationGrey   = Color(0xFF78909C)

val MedicationDistinctColors = listOf(
    Color(0xFF42A5F5),
    Color(0xFF26A69A),
    Color(0xFF7E57C2),
    Color(0xFFFFA726),
    Color(0xFFEF5350),
    Color(0xFF66BB6A),
    Color(0xFFEC407A),
    Color(0xFF5C6BC0),
    Color(0xFF29B6F6),
    Color(0xFF8D6E63),
)

val OhuseireGreen  = Color(0xFF3AB734)
val OhuseireYellow = Color(0xFFEFEF33)
val OhuseireRed    = Color(0xFFF13838)

const val MedicationStripAlpha = 0.30f
const val MedicationBandAlpha  = 0.08f
const val MedicationRowAlpha   = 0.06f

val SeverityNone     = Color(0xFF9E9E9E)
val SeverityLow      = Color(0xFF43A047)
val SeverityModerate = Color(0xFFF9A825)
val SeverityHigh     = Color(0xFFE65100)
val SeverityVeryHigh = Color(0xFFC62828)

val SymptomMarkColor = Color(0xFFE53935)

const val MarkedDayBadgeTintAlpha = 0.12f

val SymptomFeelingColors = listOf(
    Magenta90,
    Color(0xFFF48FB1),
    Color(0xFFD81B60),
    Magenta40,
    Color(0xFF880E4F)
)

fun symptomFeelingColor(feeling: Int): Color = SymptomFeelingColors[feeling.coerceIn(1, 5) - 1]

fun symptomFeelingTextColor(feeling: Int): Color =
    if (feeling.coerceIn(1, 5) <= 2) Magenta10 else Color.White

internal val LightColors = lightColorScheme(
    primary             = Green40,
    onPrimary           = Color.White,
    primaryContainer    = Green90,
    onPrimaryContainer  = Green10,
    secondary           = Amber40,
    onSecondary         = Color.White,
    secondaryContainer  = Amber90,
    onSecondaryContainer = Amber10,
    tertiary            = Magenta40,
    onTertiary          = Color.White,
    tertiaryContainer   = Magenta90,
    onTertiaryContainer = Magenta10,
    error               = Color(0xFFBA1A1A),
    onError             = Color.White,
    errorContainer      = Red90,
    onErrorContainer    = Red10,
    background          = NeutralGreen99,
    onBackground        = NeutralGreen10,
    surface             = Color.White,
    onSurface           = NeutralGreen10,
    surfaceVariant      = NeutralGreen95,
    onSurfaceVariant    = Color(0xFF44483D),
    surfaceTint         = Green40,
    inverseSurface      = NeutralGreen20,
    inverseOnSurface    = NeutralGreen95,
    inversePrimary      = Green80,
    outline             = Color(0xFF74796C),
    outlineVariant      = NeutralVariant80,
    surfaceBright       = Color.White,
    surfaceDim          = NeutralGreen87,
    surfaceContainerLowest  = Color.White,
    surfaceContainerLow     = NeutralGreen97,
    surfaceContainer        = NeutralGreen95,
    surfaceContainerHigh    = NeutralGreen92,
    surfaceContainerHighest = NeutralGreen90
)

const val SubtleDividerAlpha = 0.5f

val ColorScheme.subtleDivider: Color
    get() = outlineVariant.copy(alpha = SubtleDividerAlpha)

val ColorScheme.sheetContainer: Color
    get() = surface

private val DarkColors = darkColorScheme(
    primary             = Green80,
    onPrimary           = Green20,
    primaryContainer    = Green30,
    onPrimaryContainer  = Green90,
    secondary           = Amber80,
    onSecondary         = Amber20,
    secondaryContainer  = Amber30,
    onSecondaryContainer = Amber90,
    error               = Color(0xFFFFB4AB),
    onError             = Color(0xFF690005),
    background          = NeutralGreen10,
    onBackground        = NeutralGreen90,
    surface             = NeutralGreen10,
    onSurface           = NeutralGreen90,
    surfaceVariant      = NeutralGreen20,
    onSurfaceVariant    = NeutralGreen90,
    outline             = Color(0xFF8E9285)
)

val OieShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small      = RoundedCornerShape(8.dp),
    medium     = RoundedCornerShape(16.dp),
    large      = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun OieTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes      = OieShapes,
        content     = content
    )
}
