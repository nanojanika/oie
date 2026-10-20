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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.PollenStation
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
import ee.nano.ui.theme.Spacing

@Composable
fun SharedContextExpandedControls(
    selectedContext: SelectedAppContext,
    profile: UserProfile,
    linkedChildren: List<LinkedChild>,
    dependents: List<DependentPerson>,
    onPersonTargetChanged: (String?) -> Unit,
    onDateRangePresetChanged: (DateRangePreset) -> Unit,
    onSharedDateRangeChanged: (String, String, Boolean) -> Unit,
    onSelectedStationChanged: (PollenStation) -> Unit,
    modifier: Modifier = Modifier,
    showPlace: Boolean = true,
    showDateRange: Boolean = true,
    showPerson: Boolean = true,
    shownPeriod: ShownPeriod? = null
) {
    val lang = LocalAppLanguage.current
    
    val selectedPreset = selectedContext.dateRangePreset
    val useCustomRange = selectedContext.useCustomRange
    
    val clock = LocalAppClock.current
    val effectiveDateRange = periodChipRange(selectedContext, shownPeriod, DateUtils.today(clock))
    
    val effectiveStartIso = effectiveDateRange.startIso.orEmpty()
    val effectiveEndIso = effectiveDateRange.endIso.orEmpty()
    val selectedStation = selectedContext.station
    
    var showStartDatePicker by rememberSaveable { mutableStateOf(false) }
    var showEndDatePicker by rememberSaveable { mutableStateOf(false) }

    Column(modifier = modifier) {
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

        Column(modifier = Modifier.semantics { isTraversalGroup = true }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.lg, vertical = Spacing.xxs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showDateRange) {
                    DateRangePreset.entries.forEach { preset ->
                        val presetSelected = !useCustomRange && preset == selectedPreset
                        FilterChip(
                            selected = presetSelected,
                            border = outlinedFilterChipBorder(selected = presetSelected),
                            onClick = { onDateRangePresetChanged(preset) },
                            label = {
                                Text(
                                    text = preset.label(lang),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (presetSelected) FontWeight.Bold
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
                    InputChip(
                        selected = useCustomRange,
                        border = outlinedInputChipBorder(selected = useCustomRange),
                        onClick = { showStartDatePicker = true },
                        label = { Text(DateUtils.isoToShortDisplay(effectiveStartIso), style = MaterialTheme.typography.labelMedium) },
                        leadingIcon = {
                            Icon(Icons.Filled.DateRange, contentDescription = AppStrings.get("pollen.start_date", lang), modifier = Modifier.size(14.dp))
                        }
                    )
                    InputChip(
                        selected = useCustomRange,
                        border = outlinedInputChipBorder(selected = useCustomRange),
                        onClick = { showEndDatePicker = true },
                        label = { Text(DateUtils.isoToShortDisplay(effectiveEndIso), style = MaterialTheme.typography.labelMedium) },
                        leadingIcon = {
                            Icon(Icons.Filled.DateRange, contentDescription = AppStrings.get("pollen.end_date", lang), modifier = Modifier.size(14.dp))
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
                    PollenStation.entries.forEach { station ->
                        FilterChip(
                            selected = station == selectedStation,
                            border = outlinedFilterChipBorder(selected = station == selectedStation),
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
                    modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs)
                )
            }
        }

        if (showDateRange && showStartDatePicker) {
            PeriodEndPicker(PeriodEnd.START, selectedContext, effectiveDateRange, shownPeriod, onSharedDateRangeChanged) {
                showStartDatePicker = false
            }
        }
        if (showDateRange && showEndDatePicker) {
            PeriodEndPicker(PeriodEnd.END, selectedContext, effectiveDateRange, shownPeriod, onSharedDateRangeChanged) {
                showEndDatePicker = false
            }
        }
    }
}

@Composable
private fun PeriodEndPicker(
    end: PeriodEnd,
    context: SelectedAppContext,
    seed: DateRange,
    shownPeriod: ShownPeriod?,
    onSharedDateRangeChanged: (String, String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val isStart = end == PeriodEnd.START
    DateInputDialog(
        title = if (isStart) AppStrings.get("pollen.start_date", lang) else AppStrings.get("pollen.end_date", lang),
        initialIso = (if (isStart) seed.startIso else seed.endIso).orEmpty(),
        lang = lang,
        bounds = pickerBounds(end, shownPeriod),
        onConfirm = { picked ->
            val (start, endIso) = periodAfterEdit(end, picked, context, seed, shownPeriod)
            onSharedDateRangeChanged(start, endIso, true)
        },
        onDismiss = onDismiss
    )
}

internal fun periodChipRange(context: SelectedAppContext, shown: ShownPeriod?, today: String): DateRange =
    if (shown == null) pickerSeedRange(context, today) else pickerSeedRange(context, shown.today, shown.range)

internal fun shouldShowOwnPersonChip(profile: UserProfile): Boolean =
    profile.nickname.isNotBlank()

internal fun pickerSeedRange(
    context: SelectedAppContext,
    today: String,
    shownRange: DateRange? = null
): DateRange =
    shownRange?.takeIf { it.isComplete }
        ?: context.dateRange.takeIf { it.isComplete }
        ?: DateRange.of(DateUtils.addDays(today, -(context.dateRangePreset.days - 1)), today)
