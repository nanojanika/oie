package ee.nano.ui.pollen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.enum.PollenTrend
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.PollenStats
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.theme.textColor
import ee.nano.ui.theme.color
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import ee.nano.util.fixedDecimal
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.measurementValue
import ee.nano.ui.theme.Spacing

@Composable
fun TrendArrow(trend: PollenTrend, modifier: Modifier = Modifier) {
    val (symbol, level) = when (trend) {
        PollenTrend.UP     -> "↑" to PollenSeverity.HIGH
        PollenTrend.DOWN   -> "↓" to PollenSeverity.LOW
        PollenTrend.STABLE -> "→" to PollenSeverity.NONE
    }
    val color = level.textColor(MaterialTheme.colorScheme)
    Text(symbol, modifier = modifier, style = MaterialTheme.typography.bodyLarge, color = color, fontWeight = FontWeight.Bold)
}

@Composable
internal fun StatLabel(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
        Text(value, style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f))
    }
}

private val measuredTimestamp = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2}) (\d{1,2}):(\d{1,2}):(\d{1,2})""")
private const val END_OF_DAY_HOUR = 24
private const val DATE_FIELDS = 3

fun formatMeasuredTime(measured: String, lang: AppLanguage): String {
    val time = parseMeasuredTime(measured) ?: return measured
    val shown = "${time.day.toString().padStart(2, '0')}.${time.month.number.toString().padStart(2, '0')}." +
        "${time.year}, ${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"
    return "${AppStrings.get("season.measured", lang)}$shown"
}

private fun parseMeasuredTime(measured: String): LocalDateTime? {
    val fields = measuredTimestamp.find(measured)?.groupValues?.drop(1)?.map(String::toInt) ?: return null
    val (hour, minute, second) = fields.drop(DATE_FIELDS)
    return try {
        val date = LocalDate(fields[0], fields[1], fields[2])
        if (hour == END_OF_DAY_HOUR && minute == 0 && second == 0) {
            LocalDateTime(date.plus(1, DateTimeUnit.DAY), LocalTime(0, 0))
        } else {
            LocalDateTime(date, LocalTime(hour, minute, second))
        }
    } catch (_: IllegalArgumentException) {
        null
    }
}

@Composable
fun PollenCard(
    measurement:       PollenMeasurement,
    modifier:          Modifier = Modifier,
    stats:             PollenStats? = null,
    markedDates:       Set<String>  = emptySet(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    symptomsByDate:    Map<String, List<String>> = emptyMap(),
    timeLabelOverride: String? = null
) {
    val lang      = LocalAppLanguage.current
    val indicator = PollenIndicator.fromId(measurement.indicator)
    val severity  = PollenSeverity.fromMeasured(measurement.concentration, indicator)
    val timeLabel = timeLabelOverride ?: formatMeasuredTime(measurement.measured, lang)

    var descriptionExpanded by rememberSaveable { mutableStateOf(false) }

    Card(
        modifier  = modifier.fillMaxWidth(),
        shape     = MaterialTheme.shapes.large,
        colors    = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(Spacing.lg)) {

            FlowRow(
                modifier              = Modifier.fillMaxWidth(),
                itemVerticalAlignment = Alignment.CenterVertically,
                verticalArrangement   = Arrangement.spacedBy(Spacing.xs)
            ) {
                Row(
                    verticalAlignment    = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    Text(indicator?.icon ?: "🌿", fontSize = EmojiSize.Card)
                    Text(
                        text       = indicator?.displayName(lang) ?: "${measurement.indicator}",
                        style      = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines   = 1,
                        overflow   = TextOverflow.Ellipsis,
                        modifier   = Modifier.weight(1f, fill = false)
                    )
                    if (indicator != null) {
                        val infoState = AppStrings.get(if (descriptionExpanded) "a11y.expanded" else "a11y.collapsed", lang)
                        IconButton(
                            onClick  = { descriptionExpanded = !descriptionExpanded },
                            modifier = Modifier.semantics { stateDescription = infoState }
                        ) {
                            Icon(
                                imageVector        = Icons.Outlined.Info,
                                contentDescription = AppStrings.get("pollen.info_about", lang)
                                    .replace("{name}", indicator.displayName(lang)),
                                tint               = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                                modifier           = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                Row(
                    modifier             = Modifier.weight(1f),
                    verticalAlignment    = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)
                ) {
                    if (stats != null) TrendArrow(stats.trend)
                    SeverityBadge(severity)
                }
            }

            AnimatedVisibility(
                visible = descriptionExpanded,
                enter   = expandVertically() + fadeIn(),
                exit    = shrinkVertically() + fadeOut()
            ) {
                Text(
                    text     = indicator?.description(lang) ?: "",
                    style    = MaterialTheme.typography.bodySmall,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f),
                    modifier = Modifier.padding(top = Spacing.sm)
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                verticalAlignment     = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                Text(
                    text       = measurement.value,
                    style      = MaterialTheme.typography.measurementValue,
                    color      = severity.textColor(MaterialTheme.colorScheme)
                )
                Text(
                    text     = AppStrings.get("season.unit", lang),
                    style    = MaterialTheme.typography.bodyMedium,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    modifier = Modifier.padding(bottom = 5.dp)
                )
            }

            Spacer(Modifier.height(10.dp))
            SeverityBar(severity)

            if (stats != null && stats.totalReadings > 1) {
                val unit = AppStrings.get("season.unit", lang)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.lg)
                ) {
                    val average = fixedDecimal(stats.avgValue, 1).let { if (lang == AppLanguage.ET) it.replace('.', ',') else it }
                    StatLabel(AppStrings.get("stats.avg", lang), "$average $unit")
                    StatLabel(
                        AppStrings.get("stats.peak", lang),
                        "${stats.maxValue.toInt()} $unit  •  ${DateUtils.isoToDisplay(stats.peakDate)}"
                    )
                }
            }

            if (stats != null && stats.dataPoints.size >= 2) {
                Spacer(Modifier.height(Spacing.md))
                PollenSparkline(
                    dataPoints           = stats.dataPoints,
                    lineColor            = severity.color,
                    indicator            = indicator,
                    markedDates          = markedDates,
                    medicationPeriods    = medicationPeriods,
                    useSeverityColoring  = true,
                    symptomsByDate       = symptomsByDate,
                    modifier             = Modifier.fillMaxWidth().height(52.dp)
                )
            }

            if (timeLabel.isNotBlank()) {
                Spacer(Modifier.height(Spacing.sm))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        text  = timeLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    )
                    if (measurement.isForecast) {
                        Text(
                            text = "(${AppStrings.get("forecast.label.forecasted", lang)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
