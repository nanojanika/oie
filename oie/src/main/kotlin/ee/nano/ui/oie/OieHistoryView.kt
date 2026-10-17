package ee.nano.ui.oie

import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.dayTotal
import ee.nano.domain.model.totalSeverity
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.diary.medicationCategoryColor
import ee.nano.ui.theme.MarkedDayBadgeTintAlpha
import ee.nano.ui.theme.MedicationGrey
import ee.nano.ui.theme.SymptomMarkColor
import ee.nano.ui.theme.color
import ee.nano.ui.theme.textColor
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.labelExtraSmall
import ee.nano.ui.theme.Spacing

@Composable
fun OieHistoryView(
    measurements:      List<OieMeasurement>,
    modifier:          Modifier = Modifier,
    markedDates:       Set<String> = emptySet(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    symptomsByDate:    Map<String, List<String>> = emptyMap(),
    lastMeasuredDate:  String? = null,
    dateRange:         DateRange? = null,
    station:           OieStation = OieStation.DEFAULT
) {
    val lang = LocalAppLanguage.current
    val readingsByDayNewestFirst = measurements
        .groupBy { it.date }
        .entries
        .sortedByDescending { it.key }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val twoColumns = maxWidth >= TWO_COLUMN_MIN_WIDTH

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SeasonBanner(
                    station = station,
                    lastMeasuredDate = lastMeasuredDate,
                    dateRange = dateRange,
                    measurements = measurements,
                    showLegend = false
                )
            }

            item {
                Text(
                    text  = AppStrings.get("history.daily_readings", lang),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = Spacing.xs)
                )
            }

            if (twoColumns) {
                val pairs = readingsByDayNewestFirst.chunked(2)
                items(pairs, key = { it.first().key }) { pair ->
                    Row(
                        modifier              = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { (dateIso, readings) ->
                            Box(modifier = Modifier.weight(1f)) {
                                DayCard(
                                    dateIso           = dateIso,
                                    readings          = readings,
                                    isMarked          = dateIso in markedDates,
                                    medicationPeriods = medicationPeriods,
                                    symptoms          = symptomsByDate[dateIso] ?: emptyList()
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            } else {
                items(readingsByDayNewestFirst, key = { it.key }) { (dateIso, readings) ->
                    DayCard(
                        dateIso           = dateIso,
                        readings          = readings,
                        isMarked          = dateIso in markedDates,
                        medicationPeriods = medicationPeriods,
                        symptoms          = symptomsByDate[dateIso] ?: emptyList()
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(Spacing.sm)) }
        }
    }
}

private val TWO_COLUMN_MIN_WIDTH = 600.dp

@Composable
private fun DayCard(
    dateIso:           String,
    readings:          List<OieMeasurement>,
    isMarked:          Boolean = false,
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    symptoms:          List<String> = emptyList()
) {
    val lang = LocalAppLanguage.current
    val displayDate   = DateUtils.formatDisplayDate(dateIso, lang)
    val totalIndex    = readings.dayTotal()
    val totalSeverity = readings.totalSeverity()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.medium,
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(Spacing.md)) {

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment    = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text       = displayDate,
                        style      = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color      = MaterialTheme.colorScheme.onSurface
                    )
                    if (readings.any { it.isForecast }) {
                        Text(
                            text = "(${AppStrings.get("forecast.label.forecasted", lang)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (isMarked) {
                        MarkedDayBadge()
                    }
                    if (symptoms.isNotEmpty()) {
                        AllergySymptomsBadge(symptoms)
                    }
                    val activeMeds = medicationPeriods.filter { it.isActiveOnDate(dateIso) }
                    if (activeMeds.isNotEmpty()) {
                        MedicationDayBadge(activeMeds)
                    }
                }
                TotalIndexChip(total = totalIndex, severity = totalSeverity)
            }

            Spacer(modifier = Modifier.height(Spacing.sm))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                readings
                    .filter { (it.concentration ?: 0f) > 0f }
                    .sortedByDescending { it.concentration ?: 0f }
                    .forEach { m ->
                        IndicatorChip(measurement = m)
                    }

                if (readings.all { (it.concentration ?: 0f) == 0f }) {
                    Text(
                        text  = AppStrings.get("severity.none", lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.40f)
                    )
                }
            }
        }
    }
}

@Composable
private fun TotalIndexChip(total: Int, severity: OieSeverity) {
    val description = dayTotalChipDescription(total, severity, LocalAppLanguage.current)
    Row(
        modifier = Modifier
            .clearAndSetSemantics { contentDescription = description }
            .clip(RoundedCornerShape(50))
            .background(severity.color.copy(alpha = ee.nano.ui.theme.SeverityTints.Chip))
            .padding(horizontal = Spacing.sm, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        OhuseireOieLevelBadge(severity = severity, sizeDp = 14)
        Text(
            text       = "Σ $total",
            style      = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color      = severity.textColor(MaterialTheme.colorScheme)
        )
    }
}

@Composable
private fun IndicatorChip(measurement: OieMeasurement) {
    val lang = LocalAppLanguage.current
    val indicator = OieIndicator.fromId(measurement.indicator)
    val severity  = OieSeverity.fromMeasured(measurement.concentration, indicator)

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        Text(
            text     = indicator?.icon ?: "🌿",
            fontSize = EmojiSize.SpeciesChip
        )
        Text(
            text  = indicator?.displayName(lang) ?: "${measurement.indicator}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(Spacing.xxs))
        Text(
            text       = measurement.value,
            style      = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color      = severity.textColor(MaterialTheme.colorScheme)
        )
    }
}

@Composable
internal fun MedicationDayBadge(medications: List<MedicationPeriodDisplay>, modifier: Modifier = Modifier) {
    val visible  = medications.take(2)
    val overflow = medications.size - visible.size
    Row(
        modifier              = modifier,
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)
    ) {
        visible.forEach { med ->
            val color = medicationCategoryColor(med.category, med.medicationName)
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = color.copy(alpha = 0.12f)
            ) {
                Text(
                    text     = med.category.icon,
                    style    = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 3.dp, vertical = Spacing.xxs)
                )
            }
        }
        if (overflow > 0) {
            Text(
                text     = "+$overflow",
                style    = MaterialTheme.typography.labelExtraSmall,
                color    = MedicationGrey
            )
        }
    }
}

@Composable
internal fun MarkedDayBadge(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        color = SymptomMarkColor.copy(alpha = MarkedDayBadgeTintAlpha)
    ) {
        Text(
            text     = MARKED_DAY_ICON,
            style    = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color    = SymptomMarkColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = Spacing.xxs)
        )
    }
}

@Composable
internal fun AllergySymptomsBadge(symptoms: List<String>, modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        symptoms.take(3).forEach { s ->
            val icon = s.takeWhile { !it.isLetterOrDigit() && !it.isWhitespace() }.trim()
            if (icon.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f)
                ) {
                    Text(
                        text = icon,
                        fontSize = EmojiSize.Chip,
                        modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xxs)
                    )
                }
            }
        }
    }
}
