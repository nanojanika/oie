package ee.nano.ui.forecast

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.SharedContextExpandedControls
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.common.SymptomMarkX
import ee.nano.ui.oie.OieCard
import ee.nano.ui.oie.OieViewModel
import ee.nano.ui.theme.MedicationBlue
import ee.nano.ui.theme.MedicationGrey
import ee.nano.ui.theme.SymptomMarkColor
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OieForecastSectionContent(
    viewModel: OieForecastViewModel,
    oieViewModel: OieViewModel,
    syncViewModel: SyncViewModel,
    onOpenMeasuredOie: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val state by viewModel.uiState.collectAsState()
    val activeTab by viewModel.activeTab.collectAsState()
    val headerExpanded by syncViewModel.forecastHeaderExpanded.collectAsState()
    val selectedContext by syncViewModel.selectedContext.collectAsState()
    val ownProfile by syncViewModel.activeProfile.collectAsState()
    val linkedChildren by syncViewModel.linkedChildren.collectAsState()
    val dependents by syncViewModel.dependents.collectAsState()

    val showSymptoms by oieViewModel.showSymptoms.collectAsState()
    val symptomMarked by oieViewModel.symptomMarkedDates.collectAsState()
    val showMedications by oieViewModel.showMedications.collectAsState()
    val medicationPeriods by oieViewModel.medicationPeriods.collectAsState()
    val selectedChildUids by syncViewModel.selectedChildUids.collectAsState()
    val childrenSymptomMarks by syncViewModel.childrenSymptomMarks.collectAsState()
    val hasLinkedParents by syncViewModel.hasLinkedParents.collectAsState()
    val isGuestSession by syncViewModel.isGuestSession.collectAsState()
    val showOwnData by syncViewModel.showOwnData.collectAsState()
    val remoteOwnSymptomMarks by syncViewModel.remoteOwnSymptomMarks.collectAsState()
    val remoteOwnMedEntries by syncViewModel.remoteOwnMedicationEntries.collectAsState()
    val remoteOwnMedRecords by syncViewModel.remoteOwnMedicationRecords.collectAsState()
    val childrenMedEntries by syncViewModel.childrenMedicationEntries.collectAsState()
    val childrenMedRecords by syncViewModel.childrenMedicationRecords.collectAsState()
    val allMedicationRecords by oieViewModel.allMedicationRecords.collectAsState()
    val allSymptoms by oieViewModel.allSymptoms.collectAsState()
    val monitoredSymptomId by oieViewModel.monitoredSymptomId.collectAsState()

    val isLandscape = rememberIsLandscape()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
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
                MedicationPeriodDisplay(record.name, record.category, entry.startDate, entry.endDate, entry.status)
            }
        }
        !showOwnData || !showMedications -> emptyList()
        hasLinkedParents || isGuestSession -> {
            val localKeys = medicationPeriods.map { it.startDate to it.medicationName }.toSet()
            val recordsById = (allMedicationRecords + remoteOwnMedRecords).associateBy { it.id }
            val extraPeriods = remoteOwnMedEntries.mapNotNull { entry ->
                val record = recordsById[entry.medicationId] ?: return@mapNotNull null
                if ((entry.startDate to record.name) in localKeys) return@mapNotNull null
                MedicationPeriodDisplay(record.name, record.category, entry.startDate, entry.endDate, entry.status)
            }
            medicationPeriods + extraPeriods
        }
        else -> medicationPeriods
    }

    val effectiveMarkedDates: Set<String> = when {
        !showSymptoms -> emptySet()
        selectedChildUid != null -> childrenSymptomMarks[selectedChildUid]?.map { it.date }?.toSet() ?: emptySet()
        !showOwnData -> emptySet()
        else -> symptomMarked + remoteOwnDates
    }

    LaunchedEffect(viewModel) {
        viewModel.loadLatestForecast()
    }

    LaunchedEffect(selectedContext.station) {
        viewModel.selectLocation(OieForecastLocation.fromStation(selectedContext.station))
    }

    Column(modifier = Modifier
        .fillMaxSize()
        .nestedScroll(scrollBehavior.nestedScrollConnection)) {

        AdaptiveTopBar(
            title = AppStrings.get("forecast.title", lang),
            isLandscape = isLandscape,
            centerContent = {
                CompactSharedContextSummary(
                    selectedContext = selectedContext,
                    profile = ownProfile,
                    linkedChildren = linkedChildren,
                    dependents = dependents,
                    showPlace = true,
                    onExpandControls = { syncViewModel.setForecastHeaderExpanded(true) }
                )
            },
            actions = {
                IconButton(onClick = { viewModel.retryForecastRead() }) {
                    Icon(Icons.Default.Refresh, contentDescription = AppStrings.get("oie.refresh", lang))
                }
                IconButton(onClick = { syncViewModel.setForecastHeaderExpanded(!headerExpanded) }) {
                    Icon(
                        imageVector = if (headerExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (headerExpanded) AppStrings.get("oie.collapse_header", lang)
                        else AppStrings.get("oie.expand_header", lang)
                    )
                }
            },
            scrollBehavior = scrollBehavior
        )

        AnimatedVisibility(
            visible = headerExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column {
                SharedContextExpandedControls(
                    syncViewModel = syncViewModel,
                    isLandscape = isLandscape,
                    showPlace = true
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = showSymptoms,
                        onClick = { oieViewModel.toggleShowSymptoms() },
                        label = { Text(AppStrings.get("oie.symptoms", lang), style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    )
                    if (showSymptoms && allSymptoms.isNotEmpty()) {
                        var symptomMenuExpanded by remember { mutableStateOf(false) }
                        val selectedSymptom = allSymptoms.firstOrNull { it.id == monitoredSymptomId }
                        Box {
                            FilterChip(
                                selected = true,
                                onClick = { symptomMenuExpanded = true },
                                label = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        if (selectedSymptom == null) SymptomMarkX()
                                        Text(
                                            text = selectedSymptom?.let { "${it.icon} ${AppStrings.translateSymptomName(it.nameEt, lang)}" }
                                                ?: AppStrings.get("oie.wellbeing_default", lang),
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (monitoredSymptomId != null) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = if (monitoredSymptomId != null) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            )
                            DropdownMenu(expanded = symptomMenuExpanded, onDismissRequest = { symptomMenuExpanded = false }) {
                                DropdownMenuItem(
                                    text = {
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
                                        text = { Text("${symptom.icon} ${AppStrings.translateSymptomName(symptom.nameEt, lang)}", style = MaterialTheme.typography.labelSmall) },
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
                        onClick = { oieViewModel.toggleShowMedications() },
                        label = { Text(AppStrings.get("oie.medications", lang), style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MedicationBlue.copy(alpha = 0.18f),
                            selectedLabelColor = MedicationBlue
                        )
                    )
                }
            }
        }

        val tabs = ActiveTab.entries
        TabRow(
            selectedTabIndex = tabs.indexOf(activeTab),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            tabs.forEach { tab ->
                Tab(
                    selected = tab == activeTab,
                    onClick = { viewModel.setTab(tab) },
                    modifier = if (isLandscape) Modifier.height(32.dp) else Modifier,
                    text = { Text(tab.label(lang), style = MaterialTheme.typography.labelLarge) }
                )
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            when (val currentState = state) {
                is OieForecastUiState.Loading -> ForecastLoadingContent()
                is OieForecastUiState.Content -> {
                    if (activeTab == ActiveTab.CURRENT) {
                        TrendsView(
                            state = currentState,
                            markedDates = effectiveMarkedDates,
                            medicationPeriods = effectiveMedicationPeriods,
                            onOpenMeasuredOie = onOpenMeasuredOie
                        )
                    } else {
                        ValuesView(
                            state = currentState,
                            markedDates = effectiveMarkedDates,
                            medicationPeriods = effectiveMedicationPeriods
                        )
                    }
                }
                is OieForecastUiState.Unavailable -> ForecastUnavailableContent(
                    reasonKey = currentState.reasonKey,
                    onRetry = viewModel::retryForecastRead,
                    onOpenMeasuredOie = onOpenMeasuredOie
                )
                is OieForecastUiState.Error -> ForecastUnavailableContent(
                    reasonKey = currentState.messageKey,
                    isError = true,
                    onRetry = viewModel::retryForecastRead,
                    onOpenMeasuredOie = onOpenMeasuredOie
                )
            }
        }
    }
}

@Composable
private fun ForecastLoadingContent() {
    val lang = LocalAppLanguage.current
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(52.dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 4.dp
            )
            Text(
                text = AppStrings.get("forecast.loading", lang),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ForecastUnavailableContent(
    reasonKey: String,
    isError: Boolean = false,
    onRetry: () -> Unit,
    onOpenMeasuredOie: () -> Unit
) {
    val lang = LocalAppLanguage.current
    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopCenter) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = AppStrings.get(
                        if (isError) "error.title" else "forecast.empty.title",
                        lang
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = AppStrings.get(reasonKey, lang),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Start
                )
                Spacer(Modifier.height(2.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onRetry
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(AppStrings.get("forecast.retry", lang))
                    }
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onOpenMeasuredOie
                    ) {
                        Text(AppStrings.get("forecast.open_measured", lang))
                    }
                }
            }
        }
    }
}

@Composable
private fun TrendsView(
    state: OieForecastUiState.Content,
    markedDates: Set<String>,
    medicationPeriods: List<MedicationPeriodDisplay>,
    onOpenMeasuredOie: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val snapshot = state.snapshot
    val disclaimer = AppStrings.get("forecast.disclaimer", lang)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (snapshot.isStale) {
            item { StaleBanner() }
        }

        items(state.sortedSpeciesKeys) { key ->
            val measurement = state.latestMeasurements[key]
            val stats = state.stats[key]
            if (measurement != null) {
                OieCard(
                    measurement = measurement,
                    stats = stats,
                    markedDates = markedDates,
                    medicationPeriods = medicationPeriods
                )
            }
        }

        if (state.partialSpeciesKeys.isNotEmpty()) {
            item { PartialDataNote(state.partialSpeciesKeys) }
        }
        item {
            Text(
                text = disclaimer,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenMeasuredOie
            ) {
                Text(AppStrings.get("forecast.open_measured", lang))
            }
        }
    }
}

@Composable
private fun ValuesView(
    state: OieForecastUiState.Content,
    markedDates: Set<String>,
    medicationPeriods: List<MedicationPeriodDisplay>
) {
    val lang = LocalAppLanguage.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = AppStrings.get("history.daily_readings", lang),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        items(state.selectableDays) { day ->
            ForecastDayValueCard(
                day = day,
                isMarked = day.date in markedDates,
                medicationPeriods = medicationPeriods
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ForecastDayValueCard(
    day: OieForecastDay,
    isMarked: Boolean = false,
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList()
) {
    val lang = LocalAppLanguage.current
    val displayDate = DateUtils.formatDisplayDate(day.date, lang)
    val readings = day.species.filter { it.visibility != "hidden" && it.isAvailable }
    val totalIndex = readings.sumOf { it.value ?: 0.0 }
    val totalSeverity = OieSeverity.fromValue(totalIndex.toFloat().toString())

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = displayDate,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (isMarked) {
                        SymptomXBadge()
                    }
                    val activeMeds = medicationPeriods.filter { it.coversDate(day.date) }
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
                    .filter { (it.value ?: 0.0) > 0.0 }
                    .sortedByDescending { it.value ?: 0.0 }
                    .forEach { s ->
                        ForecastIndicatorChip(species = s)
                    }

                if (readings.all { (it.value ?: 0.0) == 0.0 }) {
                    Text(
                        text = AppStrings.get("severity.none", lang),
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
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(severity.color)
        )
        Text(
            text = "Σ $total",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = severity.color,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun ForecastIndicatorChip(species: ee.nano.domain.model.OieForecastSpecies) {
    val lang = LocalAppLanguage.current
    val severity = OieSeverity.fromValue((species.value ?: 0.0).toFloat().toString())

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = species.icon(),
            fontSize = 13.sp
        )
        Text(
            text = if (lang == AppLanguage.EN) species.labelEn else species.labelEt,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(2.dp))
        Text(
            text = String.format(Locale.US, "%.1f", species.value ?: 0.0),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = severity.color
        )
    }
}

@Composable
private fun SymptomXBadge() {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = SymptomMarkColor.copy(alpha = 0.12f)
    ) {
        Text(
            text = "✕",
            style = MaterialTheme.typography.labelSmall,
            color = SymptomMarkColor,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun MedicationDayBadge(medications: List<MedicationPeriodDisplay>) {
    val visible = medications.take(2)
    val overflow = medications.size - visible.size
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        visible.forEach { med ->
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.12f)
            ) {
                Text(
                    text = med.category.icon,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 2.dp)
                )
            }
        }
        if (overflow > 0) {
            Text(
                text = "+$overflow",
                style = MaterialTheme.typography.labelSmall,
                color = MedicationGrey,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun StaleBanner() {
    val lang = LocalAppLanguage.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = AppStrings.get("forecast.stale.title", lang),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Text(
                text = AppStrings.get("forecast.stale.body", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}

@Composable
private fun PartialDataNote(speciesKeys: List<String>) {
    val lang = LocalAppLanguage.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = AppStrings.get("forecast.partial.title", lang),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text = AppStrings.get("forecast.partial.body", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text = speciesKeys.joinToString(", ") { speciesNameForKey(it, lang) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

private fun speciesNameForKey(speciesKey: String, lang: AppLanguage): String =
    AppStrings.get("forecast.species.${speciesKey.lowercase(Locale.US)}", lang)
