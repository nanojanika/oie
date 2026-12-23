package ee.nano.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.ThemeMode
import ee.nano.shared.generated.resources.Res
import ee.nano.shared.generated.resources.roboto_variable
import ee.nano.shared.generated.resources.roboto_variable_italic
import ee.nano.ui.common.PlatformInteractionEffects
import org.jetbrains.compose.resources.Font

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
    MedicationBlue,
    MedicationTeal,
    MedicationPurple,
    MedicationAmber,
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

val SymptomMarkLight = Color(color = 0xFF1E3A8A)
val SymptomMarkDark  = Color(color = 0xFFA3BFFA)

val ColorScheme.symptomMark: Color
    get() = if (isDark) SymptomMarkDark else SymptomMarkLight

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

val ColorScheme.isDark: Boolean
    get() = surface.luminance() < 0.5f

const val SubtleDividerAlpha = 0.5f

val ColorScheme.subtleDivider: Color
    get() = outlineVariant.copy(alpha = SubtleDividerAlpha)

val ColorScheme.sheetContainer: Color
    get() = surface

val ColorScheme.cardContainer: Color
    get() = if (isDark) surfaceContainer else surface

val ColorScheme.cardOutline: Color?
    get() = if (isDark) outlineVariant else null

private const val DARK_CARD_HINT_ALPHA        = 0.55f
private const val DARK_NESTED_CARD_HINT_ALPHA = 0.82f

fun ColorScheme.cardHintText(alpha: Float): Color =
    onSurface.copy(alpha = if (isDark) maxOf(alpha, DARK_CARD_HINT_ALPHA) else alpha)

fun ColorScheme.nestedCardHintText(alpha: Float): Color =
    onSurfaceVariant.copy(alpha = if (isDark) maxOf(alpha, DARK_NESTED_CARD_HINT_ALPHA) else alpha)

private val DarkNeutral4  = Color(0xFF0D0F0B)
private val DarkNeutral6  = Color(0xFF121410)
private val DarkNeutral12 = Color(0xFF1E201C)
private val DarkNeutral17 = Color(0xFF282B26)
private val DarkNeutral22 = Color(0xFF333530)
private val DarkNeutral24 = Color(0xFF383A34)
private val DarkVariant30 = Color(0xFF44483D)
private val DarkVariant60 = Color(0xFF8E9285)
private val Magenta30     = Color(0xFF7B1E45)
private val Magenta80     = Color(0xFFFFB0CB)

internal val DarkColors = darkColorScheme(
    primary             = Green80,
    onPrimary           = Green20,
    primaryContainer    = Green30,
    onPrimaryContainer  = Green90,
    secondary           = Amber80,
    onSecondary         = Amber20,
    secondaryContainer  = Amber30,
    onSecondaryContainer = Amber90,
    tertiary            = Magenta80,
    onTertiary          = Magenta10,
    tertiaryContainer   = Magenta30,
    onTertiaryContainer = Magenta90,
    error               = Color(0xFFFFB4AB),
    onError             = Color(0xFF690005),
    errorContainer      = Color(0xFF93000A),
    onErrorContainer    = Red90,
    background          = DarkNeutral6,
    onBackground        = NeutralGreen90,
    surface             = DarkNeutral6,
    onSurface           = NeutralGreen90,
    surfaceVariant      = DarkVariant30,
    onSurfaceVariant    = NeutralVariant80,
    surfaceTint         = Green80,
    inverseSurface      = NeutralGreen90,
    inverseOnSurface    = NeutralGreen20,
    inversePrimary      = Green40,
    outline             = DarkVariant60,
    outlineVariant      = DarkVariant30,
    surfaceBright       = DarkNeutral24,
    surfaceDim          = DarkNeutral6,
    surfaceContainerLowest  = DarkNeutral4,
    surfaceContainerLow     = NeutralGreen10,
    surfaceContainer        = DarkNeutral12,
    surfaceContainerHigh    = DarkNeutral17,
    surfaceContainerHighest = DarkNeutral22
)

fun pollenBackground(darkTheme: Boolean): Color =
    if (darkTheme) DarkColors.background else LightColors.background

val SmallCornerRadius = 8.dp
private val MediumCornerRadius = 12.dp
private val SmallCorners = RoundedCornerShape(SmallCornerRadius)
private val MediumCorners = RoundedCornerShape(MediumCornerRadius)

val PollenShapes = Shapes(
    extraSmall = SmallCorners,
    small      = SmallCorners,
    medium     = MediumCorners,
    large      = MediumCorners,
    extraLarge = MediumCorners
)

@Composable
fun ThemeMode.isDarkTheme(): Boolean = isDark(isSystemInDarkTheme())

@Composable
fun PollenTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val roboto = FontFamily(
        Font(Res.font.roboto_variable, FontWeight.Light),
        Font(Res.font.roboto_variable, FontWeight.Normal),
        Font(Res.font.roboto_variable, FontWeight.Medium),
        Font(Res.font.roboto_variable, FontWeight.SemiBold),
        Font(Res.font.roboto_variable, FontWeight.Bold),
        Font(Res.font.roboto_variable_italic, FontWeight.Light, FontStyle.Italic),
        Font(Res.font.roboto_variable_italic, FontWeight.Normal, FontStyle.Italic),
        Font(Res.font.roboto_variable_italic, FontWeight.Medium, FontStyle.Italic),
        Font(Res.font.roboto_variable_italic, FontWeight.SemiBold, FontStyle.Italic),
        Font(Res.font.roboto_variable_italic, FontWeight.Bold, FontStyle.Italic),
    )
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography  = Typography().run {
            Typography(
                displayLarge = displayLarge.copy(fontFamily = roboto),
                displayMedium = displayMedium.copy(fontFamily = roboto),
                displaySmall = displaySmall.copy(fontFamily = roboto),
                headlineLarge = headlineLarge.copy(fontFamily = roboto),
                headlineMedium = headlineMedium.copy(fontFamily = roboto),
                headlineSmall = headlineSmall.copy(fontFamily = roboto),
                titleLarge = titleLarge.copy(fontFamily = roboto),
                titleMedium = titleMedium.copy(fontFamily = roboto),
                titleSmall = titleSmall.copy(fontFamily = roboto),
                bodyLarge = bodyLarge.copy(fontFamily = roboto),
                bodyMedium = bodyMedium.copy(fontFamily = roboto),
                bodySmall = bodySmall.copy(fontFamily = roboto),
                labelLarge = labelLarge.copy(fontFamily = roboto),
                labelMedium = labelMedium.copy(fontFamily = roboto),
                labelSmall = labelSmall.copy(fontFamily = roboto),
            )
        },
        shapes      = PollenShapes
    ) {
        PlatformInteractionEffects(content)
    }
}
