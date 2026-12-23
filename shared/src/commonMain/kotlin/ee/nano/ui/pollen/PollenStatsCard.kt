package ee.nano.ui.pollen

import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenTrend
import ee.nano.domain.model.PollenStats
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ee.nano.ui.theme.Spacing

@Composable
fun PeriodStatsCard(
    stats: Map<Int, PollenStats>,
    preset: DateRangePreset,
    modifier: Modifier = Modifier,
    useCustomRange: Boolean = false,
    customStart: String? = null,
    customEnd: String? = null
) {
    val lang = LocalAppLanguage.current

    val periodLabel = periodStatsLabel(preset, useCustomRange, customStart, customEnd, lang)

    val highestPeak     = stats.maxByOrNull { it.value.maxValue }
    val highestPeakInfo = highestPeak?.key?.let { PollenIndicator.fromId(it) }
    val highestPeakStat = highestPeak?.value

    val speciesWithPollenCount = stats.values.count { it.maxValue > 0 }

    val risingCount = stats.values.count { it.trend == PollenTrend.UP }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.medium,
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text  = "${AppStrings.get("stats.period_summary", lang)}  •  $periodLabel",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.65f),
                fontWeight = FontWeight.SemiBold
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = AtLeastSpacedBy(Spacing.md, Arrangement.SpaceEvenly),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                StatCell(
                    value = highestPeakInfo?.let { "${it.icon} ${it.displayName(lang)}" } ?: "—",
                    label = AppStrings.get("stats.dominant", lang)
                )
                StatCell(
                    value = "${highestPeakStat?.maxValue?.toInt() ?: 0} ${AppStrings.get("season.unit", lang)}",
                    label = AppStrings.get("stats.peak_value", lang)
                )
                StatCell(
                    value = "$speciesWithPollenCount / ${stats.size}",
                    label = AppStrings.get("stats.active_count", lang)
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = AtLeastSpacedBy(Spacing.md, Arrangement.SpaceBetween),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                val peakDate = highestPeakStat?.peakDate
                if (!peakDate.isNullOrEmpty()) {
                    LabelledValue(
                        label = AppStrings.get("stats.peak_date", lang),
                        value = DateUtils.isoToDisplay(peakDate)
                    )
                }
                if (risingCount > 0) {
                    LabelledValue(
                        label = AppStrings.get("stats.rising", lang),
                        value = "$risingCount ${AppStrings.getPlural("stats.species", risingCount, lang)}"
                    )
                }
            }
        }
    }
}

private class AtLeastSpacedBy(
    override val spacing: Dp,
    arrangement: Arrangement.Horizontal
) : Arrangement.Horizontal by arrangement

@Composable
private fun StatCell(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text       = value,
            style      = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color      = MaterialTheme.colorScheme.onSecondaryContainer
        )
        Text(
            text  = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.60f)
        )
    }
}

@Composable
private fun LabelledValue(label: String, value: String) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text  = "$label:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.60f)
        )
        Text(
            text       = value,
            style      = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color      = MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}

internal fun periodStatsLabel(
    preset: DateRangePreset,
    useCustomRange: Boolean,
    customStart: String?,
    customEnd: String?,
    lang: AppLanguage
): String =
    if (useCustomRange && customStart != null && customEnd != null) {
        "${DateUtils.isoToDisplay(customStart)} - ${DateUtils.isoToDisplay(customEnd)}"
    } else {
        preset.label(lang)
    }
