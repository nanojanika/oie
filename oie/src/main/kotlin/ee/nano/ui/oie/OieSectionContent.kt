package ee.nano.ui.oie

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Calendar
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.DateInputDialog
import ee.nano.ui.common.ErrorState
import ee.nano.ui.common.LoadingState
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.common.SymptomMarkX
import ee.nano.ui.theme.MedicationBlue
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OieSectionContent(viewModel: OieViewModel, syncViewModel: SyncViewModel) {

    val lang = LocalAppLanguage.current

    val uiState              by viewModel.uiState.collectAsState()
    val selectedPreset       by viewModel.selectedPreset.collectAsState()
    val activeTab            by viewModel.activeTab.collectAsState()
    val showSymptoms         by viewModel.showSymptoms.collectAsState()
    val symptomMarked        by viewModel.symptomMarkedDates.collectAsState()
    val showMedications      by viewModel.showMedications.collectAsState()
    val medicationPeriods    by viewModel.medicationPeriods.collectAsState()
    val selectedStation      by viewModel.selectedStation.collectAsState()
    val useCustomRange       by viewModel.useCustomRange.collectAsState()
    val customStartDate      by viewModel.customStartDate.collectAsState()
    val customEndDate        by viewModel.customEndDate.collectAsState()
    val selectedChildUids    by syncViewModel.selectedChildUids.collectAsState()
    val childrenSymptomMarks by syncViewModel.childrenSymptomMarks.collectAsState()
    val linkedChildren       by syncViewModel.linkedChildren.collectAsState()
    val dependents           by syncViewModel.dependents.collectAsState()
    val selectedDepIds       by syncViewModel.selectedDependentIds.collectAsState()
    val showOwnData          by syncViewModel.showOwnData.collectAsState()
    val hasLinkedParents     by syncViewModel.hasLinkedParents.collectAsState()
    val remoteOwnSymptomMarks by syncViewModel.remoteOwnSymptomMarks.collectAsState()
    val remoteOwnMedEntries  by syncViewModel.remoteOwnMedicationEntries.collectAsState()
    val remoteOwnMedRecords  by syncViewModel.remoteOwnMedicationRecords.collectAsState()
    val allMedicationRecords by viewModel.allMedicationRecords.collectAsState()
    val childrenMedEntries   by syncViewModel.childrenMedicationEntries.collectAsState()
    val childrenMedRecords   by syncViewModel.childrenMedicationRecords.collectAsState()
    val ownProfile           by syncViewModel.activeProfile.collectAsState()
    val isGuestSession       by syncViewModel.isGuestSession.collectAsState()
    val monitoredSymptomId   by viewModel.monitoredSymptomId.collectAsState()
    val allSymptoms          by viewModel.allSymptoms.collectAsState()
    val selectedContext      by syncViewModel.selectedContext.collectAsState()

    val isLandscape      = rememberIsLandscape()
    val selectedChildUid = selectedChildUids.firstOrNull()

    val remoteOwnDates: Set<String> = if ((hasLinkedParents || isGuestSession) && selectedChildUid == null && showOwnData) {
        remoteOwnSymptomMarks.map { it.date }.toSet()
    } else emptySet()

    val effectiveMedicationPeriods: List<MedicationPeriodDisplay> = when {
        selectedChildUid != null -> {
            val childEntries = childrenMedEntries[selectedChildUid] ?: emptyList()
            val childRecords = (childrenMedRecords[selectedChildUid] ?: emptyList()).associateBy { it.id }
            childEntries.mapNotNull { entry ->
                val record = childRecords[entry.medicationId] ?: return@mapNotNull null
                MedicationPeriodDisplay(
                    medicationName = record.name,
                    category       = record.category,
                    startDate      = entry.startDate,
                    endDate        = entry.endDate,
                    status         = entry.status
                )
            }
        }
        !showOwnData -> emptyList()
        hasLinkedParents || isGuestSession -> {
            val localKeys   = medicationPeriods.map { it.startDate to it.medicationName }.toSet()
            val recordsById = (allMedicationRecords + remoteOwnMedRecords).associateBy { it.id }
            val extraPeriods = remoteOwnMedEntries.mapNotNull { entry ->
                val record = recordsById[entry.medicationId] ?: return@mapNotNull null
                if ((entry.startDate to record.name) in localKeys) return@mapNotNull null
                MedicationPeriodDisplay(
                    medicationName = record.name,
                    category       = record.category,
                    startDate      = entry.startDate,
                    endDate        = entry.endDate,
                    status         = entry.status
                )
            }
            medicationPeriods + extraPeriods
        }
        else -> medicationPeriods
    }

    val effectiveMarkedDates: Set<String> = when {
        !showSymptoms            -> emptySet()
        selectedChildUid != null -> childrenSymptomMarks[selectedChildUid]
                                        ?.map { it.date }?.toSet() ?: emptySet()
        !showOwnData             -> emptySet()
        else                     -> symptomMarked + remoteOwnDates
    }

    var showStartDatePicker by rememberSaveable { mutableStateOf(false) }
    var showEndDatePicker   by rememberSaveable { mutableStateOf(false) }

    var headerExpanded   by rememberSaveable { mutableStateOf(true) }

    val effectiveStartIso: String = if (useCustomRange && customStartDate != null) {
        customStartDate!!
    } else {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -selectedPreset.days)
        "%04d-%02d-%02d".format(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }
    val effectiveEndIso: String = if (useCustomRange && customEndDate != null) {
        customEndDate!!
    } else {
        val cal = Calendar.getInstance()
        "%04d-%02d-%02d".format(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }

    LaunchedEffect(effectiveStartIso, effectiveEndIso) {
        syncViewModel.setSharedDateRange(effectiveStartIso, effectiveEndIso)
    }

    LaunchedEffect(selectedStation) {
        syncViewModel.setSelectedStation(selectedStation)
    }

    LaunchedEffect(selectedContext.station) {
        if (selectedContext.station != selectedStation) {
            viewModel.setStation(selectedContext.station)
        }
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Column(modifier = Modifier
        .fillMaxSize()
        .nestedScroll(scrollBehavior.nestedScrollConnection)) {

        AdaptiveTopBar(
            title       = AppStrings.get("oie.title", lang),
            isLandscape = isLandscape,
            centerContent = {
                CompactSharedContextSummary(
                    selectedContext = selectedContext,
                    profile = ownProfile,
                    linkedChildren = linkedChildren,
                    dependents = dependents,
                    showPlace = true,
                    onExpandControls = { headerExpanded = true }
                )
            },
            actions     = {
                IconButton(onClick = { viewModel.fetchOieData() }) {
                    Icon(Icons.Default.Refresh, contentDescription = AppStrings.get("oie.refresh", lang))
                }
                IconButton(onClick = { headerExpanded = !headerExpanded }) {
                    Icon(
                        imageVector        = if (headerExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (headerExpanded) AppStrings.get("oie.collapse_header", lang)
                                             else AppStrings.get("oie.expand_header", lang)
                    )
                }
            },
            scrollBehavior = scrollBehavior
        )

        val hasUserChips = linkedChildren.isNotEmpty() || dependents.isNotEmpty()

        AnimatedVisibility(
            visible = headerExpanded,
            enter   = expandVertically() + fadeIn(),
            exit    = shrinkVertically() + fadeOut()
        ) { Column {
            if (hasUserChips) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = if (isLandscape) 8.dp else 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    val ownLabel = "${ownProfile.avatar} ${ownProfile.nickname.ifBlank { AppStrings.get("oie.mine", lang) }}"
                    FilterChip(
                        selected = showOwnData,
                        onClick  = { syncViewModel.selectExclusivePerson(null) },
                        label    = { Text(ownLabel, style = MaterialTheme.typography.labelMedium) },
                        colors   = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer,
                            containerColor         = MaterialTheme.colorScheme.surfaceVariant,
                            labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                    linkedChildren.forEach { child ->
                        FilterChip(
                            selected = child.uid in selectedChildUids,
                            onClick  = { syncViewModel.selectExclusivePerson(child.uid) },
                            label    = { Text("${child.avatar} ${child.nickname}", style = MaterialTheme.typography.labelMedium) },
                            colors   = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = child.color.copy(alpha = 0.20f),
                                selectedLabelColor     = child.color,
                                containerColor         = MaterialTheme.colorScheme.surfaceVariant,
                                labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                    dependents.forEach { dep ->
                        FilterChip(
                            selected = dep.id in selectedDepIds,
                            onClick  = { syncViewModel.selectExclusivePerson(dep.id) },
                            label    = { Text("${dep.avatar} ${dep.nickname}", style = MaterialTheme.typography.labelMedium) },
                            colors   = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = dep.color.copy(alpha = 0.20f),
                                selectedLabelColor     = dep.color,
                                containerColor         = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.40f),
                                labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = if (isLandscape) 8.dp else 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment     = Alignment.CenterVertically
            ) {
                DateRangePreset.values().forEach { preset ->
                    FilterChip(
                        selected = !useCustomRange && preset == selectedPreset,
                        onClick  = { viewModel.selectPreset(preset) },
                        label    = {
                            Text(
                                text       = preset.label(lang),
                                style      = MaterialTheme.typography.labelMedium,
                                fontWeight = if (!useCustomRange && preset == selectedPreset) FontWeight.Bold
                                             else FontWeight.Normal
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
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
                    selected    = useCustomRange,
                    onClick     = { showStartDatePicker = true },
                    label       = { Text(DateUtils.isoToShortDisplay(effectiveStartIso), style = MaterialTheme.typography.labelMedium) },
                    leadingIcon = {
                        Icon(Icons.Filled.DateRange, contentDescription = AppStrings.get("oie.start_date", lang), modifier = Modifier.size(14.dp))
                    }
                )
                InputChip(
                    selected    = useCustomRange,
                    onClick     = { showEndDatePicker = true },
                    label       = { Text(DateUtils.isoToShortDisplay(effectiveEndIso), style = MaterialTheme.typography.labelMedium) },
                    leadingIcon = {
                        Icon(Icons.Filled.DateRange, contentDescription = AppStrings.get("oie.end_date", lang), modifier = Modifier.size(14.dp))
                    }
                )
                Box(
                    modifier = Modifier
                        .height(24.dp)
                        .width(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                FilterChip(
                    selected = showSymptoms,
                    onClick  = { viewModel.toggleShowSymptoms() },
                    label    = { Text(AppStrings.get("oie.symptoms", lang), style = MaterialTheme.typography.labelMedium) },
                    colors   = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor     = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                )
                if (showSymptoms && allSymptoms.isNotEmpty()) {
                    var symptomMenuExpanded by remember { mutableStateOf(false) }
                    val selectedSymptom = allSymptoms.firstOrNull { it.id == monitoredSymptomId }
                    Box {
                        FilterChip(
                            selected = true,
                            onClick  = { symptomMenuExpanded = true },
                            label    = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    if (selectedSymptom == null) SymptomMarkX()
                                    Text(
                                        text  = selectedSymptom
                                                    ?.let { "${it.icon} ${AppStrings.translateSymptomName(it.nameEt, lang)}" }
                                                    ?: AppStrings.get("oie.wellbeing_default", lang),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = if (monitoredSymptomId != null)
                                    MaterialTheme.colorScheme.tertiaryContainer
                                else
                                    MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor     = if (monitoredSymptomId != null)
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                else
                                    MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        )
                        DropdownMenu(
                            expanded         = symptomMenuExpanded,
                            onDismissRequest = { symptomMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text    = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        SymptomMarkX()
                                        Text(AppStrings.get("oie.wellbeing_default", lang), style = MaterialTheme.typography.labelSmall)
                                    }
                                },
                                onClick = {
                                    syncViewModel.setMonitoredSymptom(null)
                                    symptomMenuExpanded = false
                                }
                            )
                            androidx.compose.material3.HorizontalDivider()
                            allSymptoms.forEach { symptom ->
                                DropdownMenuItem(
                                    text    = { Text("${symptom.icon} ${AppStrings.translateSymptomName(symptom.nameEt, lang)}", style = MaterialTheme.typography.labelSmall) },
                                    onClick = {
                                        syncViewModel.setMonitoredSymptom(symptom.id)
                                        symptomMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
                FilterChip(
                    selected = showMedications,
                    onClick  = { viewModel.toggleShowMedications() },
                    label    = { Text(AppStrings.get("oie.medications", lang), style = MaterialTheme.typography.labelMedium) },
                    colors   = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MedicationBlue.copy(alpha = 0.18f),
                        selectedLabelColor     = MedicationBlue
                    )
                )
                OieStation.entries.forEach { station ->
                    FilterChip(
                        selected = station == selectedStation,
                        onClick  = {
                            viewModel.setStation(station)
                            syncViewModel.setSelectedStation(station)
                        },
                        label    = { Text(station.name(lang), style = MaterialTheme.typography.labelMedium) },
                        colors   = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }

            if (showStartDatePicker) {
                DateInputDialog(
                    title      = AppStrings.get("oie.start_date", lang),
                    initialIso = effectiveStartIso,
                    lang       = lang,
                    onConfirm  = { newStart -> viewModel.setCustomDateRange(newStart, effectiveEndIso) },
                    onDismiss  = { showStartDatePicker = false }
                )
            }
            if (showEndDatePicker) {
                DateInputDialog(
                    title      = AppStrings.get("oie.end_date", lang),
                    initialIso = effectiveEndIso,
                    lang       = lang,
                    onConfirm  = { newEnd -> viewModel.setCustomDateRange(effectiveStartIso, newEnd) },
                    onDismiss  = { showEndDatePicker = false }
                )
            }

            val tabs = ActiveTab.values()
            TabRow(
                selectedTabIndex = tabs.indexOf(activeTab),
                containerColor   = MaterialTheme.colorScheme.surface
            ) {
                tabs.forEach { tab ->
                    Tab(
                        selected = tab == activeTab,
                        onClick  = { viewModel.setTab(tab) },
                        modifier = if (isLandscape) Modifier.height(32.dp) else Modifier,
                        text     = { Text(tab.label(lang), style = MaterialTheme.typography.labelLarge) }
                    )
                }
            }
        } }

        Box(modifier = Modifier.weight(1f)) {
            when (val state = uiState) {
                is OieUiState.Loading -> LoadingState()
                is OieUiState.Error   -> ErrorState(state.message) { viewModel.fetchOieData() }
                is OieUiState.Success -> when (activeTab) {
                    ActiveTab.CURRENT -> CurrentTab(
                        state             = state,
                        selectedPreset    = selectedPreset,
                        markedDates       = effectiveMarkedDates,
                        medicationPeriods = if (showMedications) effectiveMedicationPeriods else emptyList(),
                        station           = selectedStation
                    )
                        measurements      = state.measurements,
                        markedDates       = effectiveMarkedDates,
                        medicationPeriods = if (showMedications) effectiveMedicationPeriods else emptyList()
                    )
                }
            }
        }
    }
}

@Composable
fun CurrentTab(
    state:             OieUiState.Success,
    selectedPreset:    DateRangePreset,
    markedDates:       Set<String>   = emptySet(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    station:           OieStation = OieStation.DEFAULT
) {
    LazyColumn(
        modifier            = Modifier.fillMaxSize(),
        contentPadding      = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SeasonBanner(station = station) }
        item { PeriodStatsCard(stats = state.stats, preset = selectedPreset) }

        items(state.sortedIndicatorIds, key = { it }) { indicatorId ->
            val latest = state.measurements
                .filter { it.indicator == indicatorId }
                .maxByOrNull { it.measured }
            if (latest != null) {
                OieCard(
                    measurement       = latest,
                    stats             = state.stats[indicatorId],
                    markedDates       = markedDates,
                    medicationPeriods = medicationPeriods
                )
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}
