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
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.ui.diary.ChildFilterBar
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedContextExpandedControls(
    selectedContext: SelectedAppContext,
    profile: UserProfile,
    linkedChildren: List<LinkedChild>,
    dependents: List<DependentPerson>,
    onPersonTargetChanged: (String?) -> Unit,
    onDateRangePresetChanged: (DateRangePreset) -> Unit,
    onSharedDateRangeChanged: (String, String, Boolean) -> Unit,
    onSelectedStationChanged: (OieStation) -> Unit,
    isLandscape: Boolean,
    showPlace: Boolean = true,
    showDateRange: Boolean = true,
    showPerson: Boolean = true,
    showPresets: Boolean = true,
    forecastMode: Boolean = false
) {
    val lang = LocalAppLanguage.current
    
    val selectedPreset = selectedContext.dateRangePreset
    val useCustomRange = selectedContext.useCustomRange
    
    val usesForecastDates = forecastMode || !showPresets
    val effectiveDateRange = when {
        usesForecastDates -> selectedContext.forecastDateRange
        useCustomRange -> selectedContext.dateRange
        else -> DateRange.of(DateUtils.daysAgo(selectedPreset.days), DateUtils.today())
    }
    
    val effectiveStartIso = effectiveDateRange.startIso.orEmpty()
    val effectiveEndIso = effectiveDateRange.endIso.orEmpty()
    val selectedStation = selectedContext.station
    
    val minSelectableIso = if (usesForecastDates) {
        selectedContext.lastMeasuredDate?.let { DateUtils.nextDay(it) } ?: DateUtils.today()
    } else null

    var showStartDatePicker by rememberSaveable { mutableStateOf(false) }
    var showEndDatePicker by rememberSaveable { mutableStateOf(false) }

    Column {
        if (showPerson) {
            ChildFilterBar(
                linkedChildren = linkedChildren,
                selectedUids = if (selectedContext.activePerson is PersonTarget.LinkedChild) 
                    setOf(selectedContext.activePerson.uid) else emptySet(),
                dependents = dependents,
                selectedDepIds = if (selectedContext.activePerson is PersonTarget.ManagedDependent)
                    setOf(selectedContext.activePerson.id) else emptySet(),
                showOwnData = selectedContext.activePerson == PersonTarget.Self,
                profile = profile,
                onSelectPerson = onPersonTargetChanged,
                showOwnChip = shouldShowOwnPersonChip(profile)
            )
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
                            onClick = { onDateRangePresetChanged(preset) },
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
                        onClick = { onSharedDateRangeChanged(forecastStartIso, DateUtils.addDays(forecastStartIso, 1), true) }
                    )
                    ForecastRangePresetChip(
                        label = AppStrings.get("forecast.preset.4days", lang),
                        selected = effectiveStartIso == forecastStartIso && effectiveEndIso == DateUtils.addDays(forecastStartIso, FORECAST_HORIZON_DAYS - 1),
                        onClick = { onSharedDateRangeChanged(forecastStartIso, DateUtils.addDays(forecastStartIso, FORECAST_HORIZON_DAYS - 1), true) }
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
                        onClick = { onSelectedStationChanged(station) },
                        label = { Text(station.name(lang), style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }
        }

        if (showPlace) {
            Text(
                text = AppStrings.get("context.place_info", lang),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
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
                    onSharedDateRangeChanged(newStart, newEnd, true)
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
                    onSharedDateRangeChanged(newStart, newEnd, true)
                },
                onDismiss = { showEndDatePicker = false }
            )
        }
    }
}

internal fun shouldShowOwnPersonChip(profile: UserProfile): Boolean =
    profile.nickname.isNotBlank()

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
