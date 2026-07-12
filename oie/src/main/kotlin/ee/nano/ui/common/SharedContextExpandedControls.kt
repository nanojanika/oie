package ee.nano.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation
import ee.nano.sync.SyncViewModel
import ee.nano.ui.diary.ChildFilterBar
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedContextExpandedControls(
    syncViewModel: SyncViewModel,
    isLandscape: Boolean,
    showPlace: Boolean = true,
    showDateRange: Boolean = true,
    showPerson: Boolean = true,
    showPresets: Boolean = true,
    forecastMode: Boolean = false,
    onDateRangeChanged: ((String, String) -> Unit)? = null
) {
    val lang = LocalAppLanguage.current
    val selectedContext by syncViewModel.selectedContext.collectAsState()
    
    val selectedPreset = selectedContext.dateRangePreset
    val useCustomRange = selectedContext.useCustomRange
    
    val usesForecastDates = forecastMode || !showPresets
    val effectiveDateRange = if (usesForecastDates) selectedContext.forecastDateRange else selectedContext.dateRange
    
    val effectiveStartIso = effectiveDateRange.startIso.orEmpty()
    val effectiveEndIso = effectiveDateRange.endIso.orEmpty()
    val selectedStation = selectedContext.station
    
    val monitoredSymptomId by syncViewModel.monitoredSymptomId.collectAsState()
    val allSymptoms by syncViewModel.allSymptoms.collectAsState()

    val minSelectableIso = if (usesForecastDates) {
        selectedContext.lastMeasuredDate?.let { DateUtils.nextDay(it) } ?: DateUtils.today()
    } else null

    var showStartDatePicker by rememberSaveable { mutableStateOf(false) }
    var showEndDatePicker by rememberSaveable { mutableStateOf(false) }
    
    val updateDateRange: (String, String) -> Unit = onDateRangeChanged ?: { start, end ->
        syncViewModel.setSharedDateRange(start, end, true)
    }

    Column {
        if (showPerson) {
            ChildFilterBar(syncViewModel = syncViewModel, showOwnChip = true)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showDateRange) {
                if (showPresets) {
                    DateRangePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = !useCustomRange && preset == selectedPreset,
                            onClick = { syncViewModel.setDateRangePreset(preset) },
                            label = {
                                Text(
                                    text = preset.label(lang),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (!useCustomRange && preset == selectedPreset) FontWeight.Bold
                                    else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .height(24.dp)
                            .width(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                }
                if (forecastMode) {
                    val forecastStartIso = minSelectableIso ?: DateUtils.today()
                    ForecastRangePresetChip(
                        label = AppStrings.get("forecast.preset.2days", lang),
                        selected = effectiveStartIso == forecastStartIso && effectiveEndIso == DateUtils.addDays(forecastStartIso, 1),
                        onClick = { updateDateRange(forecastStartIso, DateUtils.addDays(forecastStartIso, 1)) }
                    )
                    ForecastRangePresetChip(
                        label = AppStrings.get("forecast.preset.4days", lang),
                        selected = effectiveStartIso == forecastStartIso && effectiveEndIso == DateUtils.addDays(forecastStartIso, FORECAST_HORIZON_DAYS - 1),
                        onClick = { updateDateRange(forecastStartIso, DateUtils.addDays(forecastStartIso, FORECAST_HORIZON_DAYS - 1)) }
                    )
                    Box(
                        modifier = Modifier
                            .height(24.dp)
                            .width(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                }
                InputChip(
                    selected = useCustomRange || usesForecastDates,
                    onClick = { showStartDatePicker = true },
                    label = { Text(DateUtils.isoToShortDisplay(effectiveStartIso), style = MaterialTheme.typography.labelMedium) },
                    leadingIcon = {
                        Icon(Icons.Filled.DateRange, contentDescription = AppStrings.get("oie.start_date", lang), modifier = Modifier.size(14.dp))
                    }
                )
                InputChip(
                    selected = useCustomRange || usesForecastDates,
                    onClick = { showEndDatePicker = true },
                    label = { Text(DateUtils.isoToShortDisplay(effectiveEndIso), style = MaterialTheme.typography.labelMedium) },
                    leadingIcon = {
                        Icon(Icons.Filled.DateRange, contentDescription = AppStrings.get("oie.end_date", lang), modifier = Modifier.size(14.dp))
                    }
                )
            }
            
            if (showPlace) {
                if (showDateRange) {
                    Box(
                        modifier = Modifier
                            .height(24.dp)
                            .width(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                }
                OieStation.entries.forEach { station ->
                    FilterChip(
                        selected = station == selectedStation,
                        onClick = { syncViewModel.setSelectedStation(station) },
                        label = { Text(station.name(lang), style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }
        }

        if (allSymptoms.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = AppStrings.get("oie.symptoms", lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                
                var symptomMenuExpanded by remember { mutableStateOf(false) }
                val selectedSymptom = allSymptoms.firstOrNull { it.id == monitoredSymptomId }
                
                Box {
                    FilterChip(
                        selected = true,
                        onClick = { symptomMenuExpanded = true },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                DynamicSymptomMarkIcon(symptom = selectedSymptom)
                                Text(
                                    text = symptomDisplayName(symptom = selectedSymptom),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = if (monitoredSymptomId != null)
                                MaterialTheme.colorScheme.tertiaryContainer
                            else
                                MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = if (monitoredSymptomId != null)
                                MaterialTheme.colorScheme.onTertiaryContainer
                            else
                                MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    )
                    DropdownMenu(
                        expanded = symptomMenuExpanded,
                        onDismissRequest = { symptomMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    DynamicSymptomMarkIcon(symptom = null)
                                    Text(AppStrings.get("oie.wellbeing_default", lang), style = MaterialTheme.typography.labelSmall)
                                }
                            },
                            onClick = {
                                syncViewModel.setMonitoredSymptom(null)
                                symptomMenuExpanded = false
                            }
                        )
                        HorizontalDivider()
                        allSymptoms.forEach { symptom ->
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        DynamicSymptomMarkIcon(symptom = symptom)
                                        Text(AppStrings.translateSymptomName(symptom.nameEt, lang), style = MaterialTheme.typography.labelSmall)
                                    }
                                },
                                onClick = {
                                    syncViewModel.setMonitoredSymptom(symptom.id)
                                    symptomMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        }

        if (showDateRange && forecastMode) {
            Text(
                text = AppStrings.get("forecast.date.horizon_info", lang),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        if (showDateRange && showStartDatePicker) {
            DateInputDialog(
                title = AppStrings.get("oie.start_date", lang),
                initialIso = effectiveStartIso,
                lang = lang,
                minSelectableIso = minSelectableIso,
                onConfirm = { newStart ->
                    val newEnd = if (usesForecastDates && effectiveEndIso < newStart) newStart else effectiveEndIso
                    updateDateRange(newStart, newEnd)
                },
                onDismiss = { showStartDatePicker = false }
            )
        }
        if (showDateRange && showEndDatePicker) {
            DateInputDialog(
                title = AppStrings.get("oie.end_date", lang),
                initialIso = effectiveEndIso,
                lang = lang,
                minSelectableIso = minSelectableIso,
                onConfirm = { newEnd ->
                    val newStart = if (usesForecastDates && effectiveStartIso > newEnd) newEnd else effectiveStartIso
                    updateDateRange(newStart, newEnd)
                },
                onDismiss = { showEndDatePicker = false }
            )
        }
    }
}

private const val FORECAST_HORIZON_DAYS = 4

@Composable
private fun ForecastRangePresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    )
}
