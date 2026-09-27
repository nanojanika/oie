package ee.nano.ui.oie

import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.OieMeasurement
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.diary.medicationCategoryColor
import ee.nano.ui.theme.MedicationGrey
import ee.nano.ui.theme.SymptomMarkColor
import ee.nano.ui.theme.subtleDivider
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun OieHistoryView(
    measurements:      List<OieMeasurement>,
    markedDates:       Set<String> = emptySet(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    symptomsByDate:    Map<String, List<String>> = emptyMap(),
    lastMeasuredDate:  String? = null,
    dateRange:         DateRange? = null,
    station:           OieStation = OieStation.DEFAULT
) {
    val lang = LocalAppLanguage.current
    val byDate = measurements
        .groupBy { it.measured.take(10) }
        .entries
        .sortedByDescending { it.key }

    val isTablet = rememberIsActualTablet()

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
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        if (isTablet) {
            val pairs = byDate.chunked(2)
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
            items(byDate, key = { it.key }) { (dateIso, readings) ->
                DayCard(
                    dateIso           = dateIso,
                    readings          = readings,
                    isMarked          = dateIso in markedDates,
                    medicationPeriods = medicationPeriods,
                    symptoms          = symptomsByDate[dateIso] ?: emptyList()
                )
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    val totalIndex    = readings.sumOf { it.value.toFloatOrNull()?.toDouble() ?: 0.0 }
    val dominantReading = readings.maxByOrNull { it.value.toFloatOrNull() ?: 0f }
    val maxVal = dominantReading?.value?.toFloatOrNull() ?: 0f
    val ind = dominantReading?.let { OieIndicator.fromId(it.indicator) }
    val totalSeverity = OieSeverity.fromMeasured(maxVal.toString(), ind)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.medium,
        colors   = CardDefaults.cardColors(
            containerColor = if (isMarked)
                MaterialTheme.colorScheme.surface
            else
                MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {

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
                        SymptomXBadge()
                    }
                    if (symptoms.isNotEmpty()) {
                        AllergySymptomsBadge(symptoms)
                    }
                    val activeMeds = medicationPeriods.filter { it.isActiveOnDate(dateIso) }
                    if (activeMeds.isNotEmpty()) {
                        MedicationDayBadge(activeMeds)
                    }
                }
                TotalIndexChip(total = totalIndex.toInt(), severity = totalSeverity)
            }

            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                readings
                    .filter { (it.value.toFloatOrNull() ?: 0f) > 0f }
                    .sortedByDescending { it.value.toFloatOrNull() ?: 0f }
                    .forEach { m ->
                        IndicatorChip(measurement = m)
                    }

                if (readings.all { (it.value.toFloatOrNull() ?: 0f) == 0f }) {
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
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(severity.color.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        OhuseireOieLevelBadge(severity = severity, sizeDp = 14)
        Text(
            text       = "Σ $total",
            style      = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color      = severity.color,
            fontSize   = 11.sp
        )
    }
}

@Composable
private fun IndicatorChip(measurement: OieMeasurement) {
    val lang = LocalAppLanguage.current
    val indicator = OieIndicator.fromId(measurement.indicator)
    val severity  = OieSeverity.fromMeasured(measurement.value, indicator)

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text     = indicator?.icon ?: "🌿",
            fontSize = 13.sp
        )
        Text(
            text  = indicator?.displayName(lang) ?: "${measurement.indicator}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(2.dp))
        Text(
            text       = measurement.value,
            style      = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color      = severity.color
        )
    }
}

@Composable
internal fun MedicationDayBadge(medications: List<MedicationPeriodDisplay>) {
    val visible  = medications.take(2)
    val overflow = medications.size - visible.size
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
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
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 2.dp)
                )
            }
        }
        if (overflow > 0) {
            Text(
                text     = "+$overflow",
                style    = MaterialTheme.typography.labelSmall,
                color    = MedicationGrey,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
internal fun SymptomXBadge() {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = SymptomMarkColor.copy(alpha = 0.12f)
    ) {
        Text(
            text     = MARKED_DAY_ICON,
            style    = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color    = SymptomMarkColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
internal fun AllergySymptomsBadge(symptoms: List<String>) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        symptoms.take(3).forEach { s ->
            val icon = s.takeWhile { !it.isLetterOrDigit() && !it.isWhitespace() }.trim()
            if (icon.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f)
                ) {
                    Text(
                        text = icon,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeekOverviewCard(
    measurements:      List<OieMeasurement>,
    markedDates:       Set<String>   = emptySet(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    symptomsByDate:    Map<String, List<String>> = emptyMap()
) {
    val byDate = measurements
        .groupBy { it.measured.take(10) }
        .entries
        .sortedByDescending { it.key }
        .take(7)

    if (byDate.isEmpty()) return

    Card(
        modifier  = Modifier.fillMaxWidth(),
        shape     = MaterialTheme.shapes.medium,
        colors    = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column {
            byDate.forEachIndexed { idx, (dateIso, readings) ->
                WeekDayRow(
                    dateIso           = dateIso,
                    readings          = readings,
                    isMarked          = dateIso in markedDates,
                    medicationPeriods = medicationPeriods,
                    symptoms          = symptomsByDate[dateIso] ?: emptyList()
                )
                if (idx < byDate.size - 1) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .padding(horizontal = 12.dp)
                            .background(MaterialTheme.colorScheme.subtleDivider)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekDayRow(
    dateIso:           String,
    readings:          List<OieMeasurement>,
    isMarked:          Boolean = false,
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    symptoms:          List<String> = emptyList()
) {
    val lang = LocalAppLanguage.current
    val displayDate   = DateUtils.formatDisplayDate(dateIso, lang)
    val totalIndex    = readings.sumOf { it.value.toFloatOrNull()?.toDouble() ?: 0.0 }
    val dominantReading = readings.maxByOrNull { it.value.toFloatOrNull() ?: 0f }
    val maxVal = dominantReading?.value?.toFloatOrNull() ?: 0f
    val ind = dominantReading?.let { OieIndicator.fromId(it.indicator) }
    val totalSeverity = OieSeverity.fromMeasured(maxVal.toString(), ind)
    val activeMeds    = medicationPeriods.filter { it.isActiveOnDate(dateIso) }
    val activeReadings = readings.filter { (it.value.toFloatOrNull() ?: 0f) > 0f }
                                 .sortedByDescending { it.value.toFloatOrNull() ?: 0f }

    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text       = displayDate,
                    style      = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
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
                if (isMarked) SymptomXBadge()
                if (symptoms.isNotEmpty()) AllergySymptomsBadge(symptoms)
                if (activeMeds.isNotEmpty()) MedicationDayBadge(activeMeds)
            }
            if (activeReadings.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    activeReadings.take(5).forEach { m ->
                        CompactOiePill(measurement = m)
                    }
                }
            } else {
                Text(
                    text     = AppStrings.get("severity.none", lang),
                    style    = MaterialTheme.typography.labelSmall,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.40f),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        TotalIndexChip(total = totalIndex.toInt(), severity = totalSeverity)
    }
}

@Composable
private fun CompactOiePill(measurement: OieMeasurement) {
    val indicator = OieIndicator.fromId(measurement.indicator)
    val severity  = OieSeverity.fromMeasured(measurement.value, indicator)

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(severity.color.copy(alpha = 0.12f))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text     = indicator?.icon ?: "🌿",
            fontSize = 11.sp
        )
        Text(
            text       = measurement.value,
            style      = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color      = severity.color,
            fontSize   = 10.sp
        )
    }
}
