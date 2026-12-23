package ee.nano.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import ee.nano.domain.enum.PollenIndicator

private val LightIndicatorSeriesColors: List<Color> = listOf(
    Color(0xFF419C45),
    Color(0xFF9C27B0),
    Color(0xFFC27A05),
    Color(0xFF8D6E63),
    Color(0xFF239A8E),
    Color(0xFFEF5350),
    Color(0xFF5C6BC0),
    Color(0xFF0991CF),
)

private val DarkIndicatorSeriesColors: List<Color> = listOf(
    Color(0xFF43A047),
    Color(0xFFC044D6),
    Color(0xFFF9A825),
    Color(0xFF967569),
    Color(0xFF26A69A),
    Color(0xFFEF5350),
    Color(0xFF6B78C6),
    Color(0xFF29B6F6),
)

internal val ColorScheme.indicatorSeriesColors: List<Color>
    get() = if (isDark) DarkIndicatorSeriesColors else LightIndicatorSeriesColors

private val IndicatorSeriesSlots: Map<PollenIndicator, Int> =
    PollenIndicator.entries.sortedBy { it.id }.withIndex().associate { (slot, indicator) -> indicator to slot }

fun ColorScheme.indicatorSeriesColor(indicator: PollenIndicator): Color =
    indicatorSeriesColors.let { it[IndicatorSeriesSlots.getValue(indicator) % it.size] }

val ColorScheme.sumSeriesColor: Color
    get() = if (isDark) Color(0xFFBDBDBD) else Color(0xFF424242)

val ColorScheme.chartAxisLabel: Color
    get() = onSurfaceVariant

val ColorScheme.chartGridLine: Color
    get() = Color.Gray.copy(alpha = 0.25f)

val ColorScheme.forecastLineLegend: Color
    get() = if (isDark) onSurfaceVariant.copy(alpha = 0.6f) else Color.Gray.copy(alpha = 0.6f)

@Immutable
data class PersonColor(val accent: Color, val label: Color)

private val ChildAccents = listOf(
    Color(0xFF4CAF50), Color(0xFF2196F3), Color(0xFFFF9800), Color(0xFF9C27B0),
    Color(0xFFF44336), Color(0xFF00BCD4), Color(0xFFFF5722), Color(0xFF3F51B5),
)
private val ChildLabelsLight = listOf(
    Color(0xFF306F33), Color(0xFF0963AA), Color(0xFF945800), Color(0xFF9525A8),
    Color(0xFFBF170A), Color(0xFF006F7D), Color(0xFFB62C00), Color(0xFF3F51B5),
)
private val ChildLabelsDark = listOf(
    Color(0xFF4CAF50), Color(0xFF2196F3), Color(0xFFFF9800), Color(0xFFC95DDB),
    Color(0xFFF65E53), Color(0xFF00BCD4), Color(0xFFFF5722), Color(0xFF7A87D1),
)

private val DependentAccents = listOf(
    Color(0xFFF06292), Color(0xFFAB47BC), Color(0xFF26C6DA), Color(0xFFFF8A65),
    Color(0xFF8D6E63), Color(0xFF78909C), Color(0xFF9CCC65), Color(0xFFFFCA28),
)
private val DependentLabelsLight = listOf(
    Color(0xFFC0124D), Color(0xFF913AA0), Color(0xFF15707B), Color(0xFFC12E00),
    Color(0xFF755B52), Color(0xFF526670), Color(0xFF4F7226), Color(0xFF896700),
)
private val DependentLabelsDark = listOf(
    Color(0xFFF06292), Color(0xFFBE70CB), Color(0xFF26C6DA), Color(0xFFFF8A65),
    Color(0xFFA78B81), Color(0xFF8197A2), Color(0xFF9CCC65), Color(0xFFFFCA28),
)

private val LightChildColors = ChildAccents.zip(ChildLabelsLight, ::PersonColor)
private val DarkChildColors = ChildAccents.zip(ChildLabelsDark, ::PersonColor)
private val LightDependentColors = DependentAccents.zip(DependentLabelsLight, ::PersonColor)
private val DarkDependentColors = DependentAccents.zip(DependentLabelsDark, ::PersonColor)

val ColorScheme.childColors: List<PersonColor>
    get() = if (isDark) DarkChildColors else LightChildColors

val ColorScheme.dependentColors: List<PersonColor>
    get() = if (isDark) DarkDependentColors else LightDependentColors

fun ColorScheme.childColor(colorIndex: Int): PersonColor = childColors.getOrElse(colorIndex) { childColors[0] }

fun ColorScheme.dependentColor(colorIndex: Int): PersonColor = dependentColors.getOrElse(colorIndex) { dependentColors[0] }

val MedicationOtherColors: List<Color> = listOf(
    Color(0xFF8D6E63),
    Color(0xFF78909C),
    Color(0xFFAB47BC),
    Color(0xFFEC407A),
    Color(0xFF5C6BC0),
    Color(0xFF26C6DA),
    Color(0xFFD4E157),
    Color(0xFFFF7043),
)
