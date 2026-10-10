package ee.nano.ui.forecast

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.MonitoredSymptomSelector
import ee.nano.ui.common.SharedContextExpandedControls
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.domain.enum.OieTrend
import ee.nano.ui.oie.AllergySymptomsBadge
import ee.nano.ui.oie.MedicationDayBadge
import ee.nano.ui.oie.OhuseireOieLevelBadge
import ee.nano.ui.oie.OieCard
import ee.nano.ui.oie.BannerLastMeasuredLine
import ee.nano.ui.oie.BannerSourceLocationLine
import ee.nano.ui.oie.SeverityLegendRow
import ee.nano.ui.oie.MarkedDayBadge
import ee.nano.ui.oie.TrendArrow
import ee.nano.ui.oie.severityRangeLabel
import ee.nano.ui.theme.MedicationBlue
import ee.nano.ui.theme.color
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OieForecastSectionContent(
    viewModel: OieForecastViewModel,
    syncViewModel: SyncViewModel,
    onLanguageChanged: (AppLanguage) -> Unit,
) {
    val lang = LocalAppLanguage.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val selectedContext by syncViewModel.selectedContext.collectAsStateWithLifecycle()
    val allSymptoms by syncViewModel.allSymptoms.collectAsStateWithLifecycle()
    val monitoredSymptomIds by syncViewModel.monitoredSymptomIds.collectAsStateWithLifecycle()
    val forecastTrendMarkedDates by syncViewModel.forecastTrendMarkedDates.collectAsStateWithLifecycle()
    val forecastMarkIconsByDate by syncViewModel.forecastMarkIconsByDate.collectAsStateWithLifecycle()
    val forecastSymptomsByDate by syncViewModel.forecastSymptomsByDate.collectAsStateWithLifecycle()
    val forecastMedicationPeriods by syncViewModel.forecastMedicationPeriods.collectAsStateWithLifecycle()
    val ownProfile by syncViewModel.profile.collectAsStateWithLifecycle()
    val linkedChildren by syncViewModel.linkedChildren.collectAsStateWithLifecycle()
    val dependents by syncViewModel.dependents.collectAsStateWithLifecycle()
    val showSymptoms by syncViewModel.showSymptomsFlow.collectAsStateWithLifecycle()
    var showMedications by rememberSaveable { mutableStateOf(false) }

    val compactHeight = rememberIsCompactHeight()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val headerExpanded by syncViewModel.forecastHeaderExpanded.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.onScreenShown()
    }

    LaunchedEffect(selectedContext.station) {
        viewModel.selectLocation(OieForecastLocation.fromStation(selectedContext.station))
    }

    LaunchedEffect(state, monitoredSymptomIds, selectedContext.activePerson) {
        val content = state as? OieForecastUiState.Content
        val dates = content?.selectableDays?.map { it.date }.orEmpty()
        syncViewModel.loadForecastMarkOverlays(dates.firstOrNull(), dates.lastOrNull())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
    ) {

        AdaptiveTopBar(
            title = AppStrings.get("forecast.title", lang),
            compactHeight = compactHeight,
            centerContent = {
                CompactSharedContextSummary(
                    selectedContext = selectedContext,
                    profile = ownProfile,
                    linkedChildren = linkedChildren,
                    dependents = dependents,
                    showPlace = true,
                    showPerson = true,
                    showPeriod = false,
                    onExpandControls = {
                        syncViewModel.setForecastHeaderExpanded(true)
                    }
                )
            },
            actions = {
                IconButton(onClick = { viewModel.retryForecastRead() }) {
                    Icon(Icons.Default.Refresh, contentDescription = AppStrings.get("oie.refresh", lang))
                }
                IconButton(onClick = { syncViewModel.setForecastHeaderExpanded(!headerExpanded) }) {
                    Icon(
                        imageVector = if (headerExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (headerExpanded) AppStrings.get("oie.collapse_header", lang)
                        else AppStrings.get("oie.expand_header", lang)
                    )
                }
            },
            scrollBehavior = scrollBehavior,
            onLanguageChanged = onLanguageChanged
        )

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                AnimatedVisibility(
                    visible = headerExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column {
                        SharedContextExpandedControls(
                            selectedContext = selectedContext,
                            profile = ownProfile,
                            linkedChildren = linkedChildren,
                            dependents = dependents,
                            onPersonTargetChanged = { syncViewModel.selectExclusivePerson(it) },
                            onDateRangePresetChanged = { syncViewModel.setDateRangePreset(it) },
                            onSharedDateRangeChanged = { s, e, u -> syncViewModel.setSharedDateRange(s, e, u) },
                            onSelectedStationChanged = { syncViewModel.setSelectedStation(it) },
                            showPlace = true,
                            showPerson = true,
                            showDateRange = false,
                            showPresets = false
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
                                onClick = { syncViewModel.toggleShowSymptoms() },
                                label = { Text(AppStrings.get("oie.symptoms", lang), style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            )

                            if (showSymptoms) {
                                MonitoredSymptomSelector(
                                    monitoredSymptomIds = monitoredSymptomIds,
                                    allSymptoms = allSymptoms,
                                    onToggleSymptom = { symptomId -> syncViewModel.toggleMonitoredSymptom(symptomId) },
                                    onClearAll = { syncViewModel.clearMonitoredSymptoms() }
                                )
                            }

                            FilterChip(
                                selected = showMedications,
                                onClick = { showMedications = !showMedications },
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
                        val label = if (tab == ActiveTab.HISTORY) {
                            AppStrings.get("forecast.daily_forecast", lang)
                        } else {
                            tab.label(lang)
                        }
                        Tab(
                            selected = tab == activeTab,
                            onClick = { viewModel.setTab(tab) },
                            modifier = if (compactHeight) Modifier.height(32.dp) else Modifier,
                            text = { Text(label, style = MaterialTheme.typography.labelLarge) }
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
                                    lastMeasuredDate = selectedContext.lastMeasuredDate,
                                    markedDates = if (showSymptoms) forecastTrendMarkedDates else emptySet(),
                                    medicationPeriods = if (showMedications) forecastMedicationPeriods else emptyList(),
                                    symptomsByDate = if (showSymptoms) forecastSymptomsByDate else emptyMap()
                                )
                            } else {
                                ValuesView(
                                    state = currentState,
                                    lastMeasuredDate = selectedContext.lastMeasuredDate,
                                    markedDates = if (showSymptoms) forecastTrendMarkedDates else emptySet(),
                                    medicationPeriods = if (showMedications) forecastMedicationPeriods else emptyList(),
                                    symptomsByDate = if (showSymptoms) forecastSymptomsByDate else emptyMap()
                                )
                            }
                        }
                        is OieForecastUiState.Unavailable -> ForecastUnavailableContent(
                            reasonKey = currentState.reasonKey,
                            onRetry = viewModel::retryForecastRead
                        )
                        is OieForecastUiState.Error -> ForecastUnavailableContent(
                            reasonKey = currentState.messageKey,
                            isError = true,
                            showConnectionHint = currentState.showsConnectionHint,
                            onRetry = viewModel::retryForecastRead
                        )
                    }
                }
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
    showConnectionHint: Boolean = false,
    onRetry: () -> Unit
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
                if (showConnectionHint) {
                    Text(
                        text = AppStrings.get("error.troubleshoot", lang),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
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
                }
            }
        }
    }
}

@Composable
internal fun TrendsView(
    state: OieForecastUiState.Content,
    lastMeasuredDate: String?,
    markedDates: Set<String> = emptySet(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    symptomsByDate: Map<String, List<String>> = emptyMap()
) {
    val lang = LocalAppLanguage.current
    val snapshot = state.snapshot

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ForecastBanner(
                modelRun = lastMeasuredDate ?: snapshot.modelRunAt,
                days = state.selectableDays,
                location = state.selectedLocation,
                showLegend = true
            )
        }

        items(state.sortedSpeciesKeys, key = { it }) { key ->
            val measurement = state.latestMeasurements[key]
            val stats = state.stats[key]
            if (measurement != null) {
                OieCard(
                    measurement = measurement,
                    stats = stats,
                    markedDates = markedDates,
                    medicationPeriods = medicationPeriods,
                    symptomsByDate = symptomsByDate,
                    timeLabelOverride = ""
                )
            } else {
                ForecastSpeciesMissingRow(key)
            }
        }

        if (state.partialSpeciesKeys.isNotEmpty()) {
            item { PartialDataNote(state.partialSpeciesKeys) }
        }

        item { ForecastSpeciesInfoCard(lang) }
    }
}

@Composable
internal fun ValuesView(
    state: OieForecastUiState.Content,
    lastMeasuredDate: String?,
    markedDates: Set<String> = emptySet(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    symptomsByDate: Map<String, List<String>> = emptyMap()
) {
    val lang = LocalAppLanguage.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            ForecastBanner(
                modelRun = lastMeasuredDate ?: state.snapshot.modelRunAt,
                days = state.selectableDays,
                location = state.selectedLocation,
                showLegend = false
            )
        }
        items(state.selectableDays) { day ->
            ForecastDayValueCard(
                day = day,
                isMarked = day.date in markedDates,
                medicationPeriods = medicationPeriods,
                symptoms = symptomsByDate[day.date] ?: emptyList()
            )
        }

        if (state.partialSpeciesKeys.isNotEmpty()) {
            item { PartialDataNote(state.partialSpeciesKeys) }
        }

        item { ForecastSpeciesInfoCard(lang) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ForecastDayValueCard(
    day: OieForecastDay,
    isMarked: Boolean = false,
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    symptoms: List<String> = emptyList()
) {
    val lang = LocalAppLanguage.current
    val displayDate = DateUtils.isoToDisplay(day.date)
    val visible = day.species.filter { it.visibility != "hidden" }
    val readings = visible.filter { it.isAvailable && it.value != null }
    val missing = visible.filterNot { it.isAvailable && it.value != null }
    val totalIndex = readings.sumOf { it.value ?: 0.0 }
    val totalSeverity = OieSeverity.fromForecast(totalIndex.toFloat().toString())
    val activeMeds = medicationPeriods.filter { it.isActiveOnDate(day.date) }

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
                        MarkedDayBadge()
                    }
                    if (symptoms.isNotEmpty()) {
                        AllergySymptomsBadge(symptoms)
                    }
                    if (activeMeds.isNotEmpty()) {
                        MedicationDayBadge(activeMeds)
                    }
                }
                if (readings.isNotEmpty()) {
                    TotalIndexChip(total = forecastDayTotal(totalIndex), severity = totalSeverity)
                }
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

                if (readings.isNotEmpty() && missing.isEmpty() && readings.all { (it.value ?: 0.0) == 0.0 }) {
                    Text(
                        text = AppStrings.get("severity.none", lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.40f)
                    )
                }
            }

            if (missing.isNotEmpty() || visible.isEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (readings.isEmpty()) {
                        AppStrings.get("forecast.value.missing", lang)
                    } else {
                        "${AppStrings.get("forecast.value.missing", lang)}: " +
                            missing.joinToString(", ") { speciesNameForKey(it.speciesKey, lang) }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
                )
            }
        }
    }
}

internal fun forecastDayTotal(sum: Double): Int =
    if (sum > 0.0) maxOf(1, sum.roundToInt()) else 0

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
    val severity = OieSeverity.fromForecast(
        (species.value ?: 0.0).toFloat().toString(),
        OieIndicator.fromSpeciesKey(species.speciesKey)
    )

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ForecastBanner(
    modelRun: String?,
    days: List<OieForecastDay>,
    location: OieForecastLocation,
    showLegend: Boolean = true
) {
    val lang = LocalAppLanguage.current
    val formatted = modelRun?.let(::formatForecastDate)
    val periodText = forecastPeriodText(days, lang)
    val compactHeight = rememberIsCompactHeight()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f)
        )
    ) {
        val vPad = if (compactHeight) 12.dp else 16.dp
        val hPad = if (compactHeight) 16.dp else 20.dp
        val emojiSize = if (compactHeight) 28.sp else 36.sp

        Column(modifier = Modifier.padding(horizontal = hPad, vertical = vPad)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactHeight) 12.dp else 16.dp)
            ) {
                Text("🔮", fontSize = emojiSize)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (showLegend) {
                        Text(
                            text = AppStrings.get("legend.forecast.title", lang),
                            style = if (compactHeight) MaterialTheme.typography.titleSmall
                            else MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BannerSourceLocationLine(
                        text = "${AppStrings.get("forecast.source.brand", lang)}  •  ${location.label(lang)}",
                        isHeadline = !showLegend
                    )
                    BannerLastMeasuredLine(
                        formatted?.let { "${AppStrings.get("forecast.source.latestMeasuredForModel", lang)} $it" }
                            ?: AppStrings.get("forecast.source.modelForecast", lang)
                    )
                }
            }

            periodText?.let {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                )
            }

            if (showLegend) {
                Spacer(Modifier.height(if (compactHeight) 10.dp else 14.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SeverityLegendRow(spacing = if (compactHeight) 16.dp else 20.dp) {
                        ForecastLegendSeverityItem(OieSeverity.LOW, severityRangeLabel(OieSeverity.LOW, null, lang))
                        ForecastLegendSeverityItem(OieSeverity.MODERATE, severityRangeLabel(OieSeverity.MODERATE, null, lang))
                        ForecastLegendSeverityItem(OieSeverity.HIGH, severityRangeLabel(OieSeverity.HIGH, null, lang))
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (compactHeight) 16.dp else 20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ForecastLegendTrendItem(OieTrend.UP, AppStrings.get("legend.trend.up", lang))
                        ForecastLegendTrendItem(OieTrend.DOWN, AppStrings.get("legend.trend.down", lang))
                        ForecastLegendTrendItem(OieTrend.STABLE, AppStrings.get("legend.trend.stable", lang))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val dashColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            Canvas(modifier = Modifier.size(width = 24.dp, height = 4.dp)) {
                                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                                drawLine(
                                    color = dashColor,
                                    start = Offset(0f, size.height / 2f),
                                    end = Offset(size.width, size.height / 2f),
                                    strokeWidth = 2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    pathEffect = dashEffect
                                )
                            }
                            Text(
                                text = AppStrings.get("forecast.label.forecasted", lang),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            val disclaimer = AppStrings.get("forecast.disclaimer", lang)
            Text(
                text = disclaimer,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                lineHeight = 14.sp
            )
        }
    }
}

private fun formatForecastDate(isoOrInstant: String): String {
    val date = isoOrInstant.take(10)
    return if (date.length == 10) DateUtils.isoToDisplay(date) else isoOrInstant
}

private fun forecastPeriodText(days: List<OieForecastDay>, lang: AppLanguage): String? {
    val sortedDays = days.map { it.date }.sorted()
    val start = sortedDays.firstOrNull() ?: return null
    val end = sortedDays.last()
    return if (start == end) {
        AppStrings.get("forecast.trends.single_period_info", lang)
            .replace("{date}", DateUtils.isoToDisplay(start))
    } else {
        AppStrings.get("forecast.trends.period_info", lang)
            .replace("{start}", DateUtils.isoToDisplay(start))
            .replace("{end}", DateUtils.isoToDisplay(end))
    }
}

@Composable
private fun ForecastSpeciesInfoCard(lang: AppLanguage) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        )
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = AppStrings.get("forecast.species_info.title", lang),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = AppStrings.get("forecast.species_info.body", lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                )
                Text(
                    text = AppStrings.get("forecast.horizon_info.body", lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun ForecastLegendSeverityItem(severity: OieSeverity, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        OhuseireOieLevelBadge(severity = severity, sizeDp = 18)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ForecastLegendTrendItem(trend: OieTrend, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        TrendArrow(trend = trend)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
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
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text = AppStrings.get("forecast.partial.footer", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun ForecastSpeciesMissingRow(speciesKey: String) {
    val lang = LocalAppLanguage.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f)
    ) {
        Row(
            modifier = Modifier
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = OieIndicator.fromSpeciesKey(speciesKey)?.icon ?: "🌿",
                fontSize = 16.sp,
                modifier = Modifier.clearAndSetSemantics {}
            )
            Text(
                text = speciesNameForKey(speciesKey, lang),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = AppStrings.get("forecast.value.missing", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
            )
        }
    }
}

private fun speciesNameForKey(speciesKey: String, lang: AppLanguage): String =
    AppStrings.get("forecast.species.${speciesKey.lowercase(Locale.US)}", lang)
