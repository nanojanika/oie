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
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.dayTotalOf
import ee.nano.ui.common.SharedSelectionActions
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
import ee.nano.ui.oie.dayTotalChipDescription
import ee.nano.ui.oie.severityRangeLabel
import ee.nano.ui.theme.AppIcons
import ee.nano.ui.theme.MedicationBlue
import ee.nano.ui.theme.color
import ee.nano.ui.theme.textColor
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Locale
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.bodyFinePrint
import ee.nano.ui.theme.Spacing
import ee.nano.ui.common.outlinedFilterChipBorder

@Composable
fun ForecastRoute(
    viewModel: OieForecastViewModel,
    selection: SharedSelectionActions,
    onLanguageChanged: (AppLanguage) -> Unit,
) {
    var showMedications by rememberSaveable { mutableStateOf(false) }

    val uiState by remember(viewModel) { viewModel.refreshUiState() }.collectAsStateWithLifecycle()

    LifecycleStartEffect(viewModel) {
        viewModel.refreshUiState()
        viewModel.onScreenShown()
        onStopOrDispose { }
    }

    ForecastScreen(state = uiState.copy(showMedications = showMedications)) { event ->
        when (event) {
            ForecastEvent.Refresh -> viewModel.retryForecastRead()
            is ForecastEvent.HeaderExpanded -> viewModel.setHeaderExpanded(event.expanded)
            is ForecastEvent.TabSelected -> viewModel.setTab(event.tab)
            is ForecastEvent.PersonSelected -> selection.selectPerson(event.uid)
            is ForecastEvent.PresetSelected -> selection.selectPreset(event.preset)
            is ForecastEvent.SharedRangeChanged -> selection.setRange(event.start, event.end, event.useCustom)
            is ForecastEvent.StationSelected -> selection.selectStation(event.station)
            ForecastEvent.ShowSymptomsToggled -> selection.toggleShowSymptoms()
            is ForecastEvent.MonitoredSymptomToggled -> selection.toggleMonitoredSymptom(event.symptomId)
            ForecastEvent.MonitoredSymptomsCleared -> selection.clearMonitoredSymptoms()
            ForecastEvent.ShowMedicationsToggled -> showMedications = !showMedications
            is ForecastEvent.LanguageChanged -> onLanguageChanged(event.language)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForecastScreen(
    state: ForecastScreenState,
    modifier: Modifier = Modifier,
    onEvent: (ForecastEvent) -> Unit,
) {
    val headerExpanded = state.headerExpanded
    val compactHeight = rememberIsCompactHeight()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Column(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
    ) {

        ForecastTopBar(state, compactHeight, scrollBehavior, onEvent)

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                AnimatedVisibility(
                    visible = headerExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    ForecastHeaderControls(state, onEvent)
                }

                ForecastTabs(state.activeTab, compactHeight, onEvent)

                Box(modifier = Modifier.weight(1f)) {
                    ForecastBody(state, onEvent)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForecastTopBar(
    state: ForecastScreenState,
    compactHeight: Boolean,
    scrollBehavior: TopAppBarScrollBehavior,
    onEvent: (ForecastEvent) -> Unit
) {
    val lang = LocalAppLanguage.current
    val selectedContext = state.selectedContext
    val headerExpanded = state.headerExpanded
    AdaptiveTopBar(
        title = AppStrings.get("forecast.title", lang),
        compactHeight = compactHeight,
        centerContent = {
            CompactSharedContextSummary(
                selectedContext = selectedContext,
                profile = state.profile,
                linkedChildren = state.linkedChildren,
                dependents = state.dependents,
                showPlace = true,
                showPerson = true,
                showPeriod = false,
                onExpandControls = { onEvent(ForecastEvent.HeaderExpanded(true)) }
            )
        },
        actions = {
            IconButton(onClick = { onEvent(ForecastEvent.Refresh) }) {
                Icon(Icons.Default.Refresh, contentDescription = AppStrings.get("oie.refresh", lang))
            }
            IconButton(onClick = { onEvent(ForecastEvent.HeaderExpanded(!headerExpanded)) }) {
                Icon(
                    imageVector = if (headerExpanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                    contentDescription = if (headerExpanded) AppStrings.get("oie.collapse_header", lang)
                    else AppStrings.get("oie.expand_header", lang)
                )
            }
        },
        scrollBehavior = scrollBehavior,
        onLanguageChanged = { onEvent(ForecastEvent.LanguageChanged(it)) }
    )
}

@Composable
private fun ForecastTabs(activeTab: ActiveTab, compactHeight: Boolean, onEvent: (ForecastEvent) -> Unit) {
    val lang = LocalAppLanguage.current
    val tabs = ActiveTab.entries
    SecondaryTabRow(
        selectedTabIndex = tabs.indexOf(activeTab),
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = TabRowDefaults.primaryContentColor
    ) {
        tabs.forEach { tab ->
            val label = if (tab == ActiveTab.HISTORY) {
                AppStrings.get("forecast.daily_forecast", lang)
            } else {
                tab.label(lang)
            }
            Tab(
                selected = tab == activeTab,
                onClick = { onEvent(ForecastEvent.TabSelected(tab)) },
                modifier = if (compactHeight) Modifier.height(32.dp) else Modifier,
                text = { Text(label, style = MaterialTheme.typography.labelLarge) }
            )
        }
    }
}

@Composable
private fun ForecastHeaderControls(state: ForecastScreenState, onEvent: (ForecastEvent) -> Unit) {
    val lang = LocalAppLanguage.current
    val selectedContext = state.selectedContext
    val showSymptoms = state.showSymptoms
    Column {
        SharedContextExpandedControls(
            selectedContext = selectedContext,
            profile = state.profile,
            linkedChildren = state.linkedChildren,
            dependents = state.dependents,
            onPersonTargetChanged = { onEvent(ForecastEvent.PersonSelected(it)) },
            onDateRangePresetChanged = { onEvent(ForecastEvent.PresetSelected(it)) },
            onSharedDateRangeChanged = { s, e, u -> onEvent(ForecastEvent.SharedRangeChanged(s, e, u)) },
            onSelectedStationChanged = { onEvent(ForecastEvent.StationSelected(it)) },
            showPlace = true,
            showPerson = true,
            showDateRange = false
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg, vertical = Spacing.xxs),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = showSymptoms,
                border = outlinedFilterChipBorder(selected = showSymptoms),
                onClick = { onEvent(ForecastEvent.ShowSymptomsToggled) },
                label = { Text(AppStrings.get("oie.symptoms", lang), style = MaterialTheme.typography.labelMedium) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            )

            if (showSymptoms) {
                MonitoredSymptomSelector(
                    monitoredSymptomIds = selectedContext.monitoredSymptomIds,
                    allSymptoms = state.allSymptoms,
                    onToggleSymptom = { symptomId -> onEvent(ForecastEvent.MonitoredSymptomToggled(symptomId)) },
                    onClearAll = { onEvent(ForecastEvent.MonitoredSymptomsCleared) }
                )
            }

            FilterChip(
                selected = state.showMedications,
                border = outlinedFilterChipBorder(selected = state.showMedications),
                onClick = { onEvent(ForecastEvent.ShowMedicationsToggled) },
                label = { Text(AppStrings.get("oie.medications", lang), style = MaterialTheme.typography.labelMedium) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MedicationBlue.copy(alpha = 0.18f),
                    selectedLabelColor = MedicationBlue
                )
            )
        }
    }
}

@Composable
private fun ForecastBody(state: ForecastScreenState, onEvent: (ForecastEvent) -> Unit) {
    val selectedContext = state.selectedContext
    val showSymptoms = state.showSymptoms
    val overlays = state.overlays
    when (val currentState = state.forecast) {
        is OieForecastUiState.Loading -> ForecastLoadingContent()
        is OieForecastUiState.Content -> {
            val markedDates = if (showSymptoms) overlays.trendMarkedDates else emptySet()
            val medicationPeriods = if (state.showMedications) overlays.medicationPeriods else emptyList()
            val symptomsByDate = if (showSymptoms) overlays.symptomsByDate else emptyMap()
            if (state.activeTab == ActiveTab.CURRENT) {
                TrendsView(
                    state = currentState,
                    lastMeasuredDate = selectedContext.lastMeasuredDate,
                    markedDates = markedDates,
                    medicationPeriods = medicationPeriods,
                    symptomsByDate = symptomsByDate
                )
            } else {
                ValuesView(
                    state = currentState,
                    lastMeasuredDate = selectedContext.lastMeasuredDate,
                    markedDates = markedDates,
                    medicationPeriods = medicationPeriods,
                    symptomsByDate = symptomsByDate
                )
            }
        }
        is OieForecastUiState.Unavailable -> ForecastUnavailableContent(
            reasonKey = currentState.reasonKey,
            onRetry = { onEvent(ForecastEvent.Refresh) }
        )
        is OieForecastUiState.Error -> ForecastUnavailableContent(
            reasonKey = currentState.messageKey,
            isError = true,
            showConnectionHint = currentState.showsConnectionHint,
            onRetry = { onEvent(ForecastEvent.Refresh) }
        )
    }
}

@Composable
private fun ForecastLoadingContent() {
    val lang = LocalAppLanguage.current
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.lg)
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
    Box(modifier = Modifier.fillMaxSize().padding(Spacing.lg), contentAlignment = Alignment.TopCenter) {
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
                Spacer(Modifier.height(Spacing.xxs))
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onRetry
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(Spacing.sm))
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
    modifier: Modifier = Modifier,
    markedDates: Set<String> = emptySet(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    symptomsByDate: Map<String, List<String>> = emptyMap()
) {
    val lang = LocalAppLanguage.current
    val snapshot = state.snapshot

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        item {
            ForecastBanner(
                dateLine = forecastBannerDateLine(lastMeasuredDate, snapshot.modelRunAt, lang),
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
    modifier: Modifier = Modifier,
    markedDates: Set<String> = emptySet(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    symptomsByDate: Map<String, List<String>> = emptyMap()
) {
    val lang = LocalAppLanguage.current
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            ForecastBanner(
                dateLine = forecastBannerDateLine(lastMeasuredDate, state.snapshot.modelRunAt, lang),
                days = state.selectableDays,
                location = state.selectedLocation,
                showLegend = false
            )
        }
        items(state.selectableDays, key = { it.date }) { day ->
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

@Composable
internal fun ForecastDayValueCard(
    day: OieForecastDay,
    modifier: Modifier = Modifier,
    isMarked: Boolean = false,
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    symptoms: List<String> = emptyList()
) {
    val lang = LocalAppLanguage.current
    val displayDate = DateUtils.isoToDisplay(day.date)
    val visible = day.species.filter { it.visibility != "hidden" }
    val readings = visible.filter { it.isAvailable && it.value != null }
    val missing = visible.filterNot { it.isAvailable && it.value != null }
    val totalIndex = dayTotalOf(readings.map { it.value })
    val totalSeverity = OieSeverity.fromDayTotal(totalIndex)
    val activeMeds = medicationPeriods.filter { it.isActiveOnDate(day.date) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(Spacing.md)) {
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
                    TotalIndexChip(total = totalIndex, severity = totalSeverity)
                }
            }

            Spacer(modifier = Modifier.height(Spacing.sm))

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
            color = severity.textColor(MaterialTheme.colorScheme)
        )
    }
}

@Composable
private fun ForecastIndicatorChip(species: ee.nano.domain.model.OieForecastSpecies) {
    val lang = LocalAppLanguage.current
    val severity = OieSeverity.fromForecast(
        (species.value ?: 0.0).toFloat(),
        OieIndicator.fromSpeciesKey(species.speciesKey)
    )

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        Text(
            text = species.icon(),
            fontSize = EmojiSize.SpeciesChip
        )
        Text(
            text = if (lang == AppLanguage.EN) species.labelEn else species.labelEt,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(Spacing.xxs))
        Text(
            text = String.format(Locale.ROOT, "%.1f", species.value ?: 0.0),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = severity.textColor(MaterialTheme.colorScheme)
        )
    }
}

@Composable
private fun ForecastBanner(
    dateLine: String,
    days: List<OieForecastDay>,
    location: OieForecastLocation,
    showLegend: Boolean = true
) {
    val lang = LocalAppLanguage.current
    val periodText = forecastPeriodText(days, lang)
    val compactHeight = rememberIsCompactHeight()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = ee.nano.ui.theme.SeverityTints.Banner)
        )
    ) {
        val vPad = if (compactHeight) 12.dp else 16.dp
        val hPad = if (compactHeight) 16.dp else 20.dp
        val emojiSize = if (compactHeight) EmojiSize.Avatar else EmojiSize.EmptyState

        Column(modifier = Modifier.padding(horizontal = hPad, vertical = vPad)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactHeight) 12.dp else 16.dp)
            ) {
                Text("🔮", fontSize = emojiSize)
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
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
                    BannerLastMeasuredLine(dateLine)
                }
            }

            periodText?.let {
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                )
            }

            if (showLegend) {
                Spacer(Modifier.height(if (compactHeight) 10.dp else 14.dp))
                ForecastBannerLegend(compactHeight, lang)
            }

            Spacer(Modifier.height(if (compactHeight) Spacing.sm else Spacing.md))
            ForecastBannerDisclaimers(lang)
        }
    }
}

@Composable
private fun ForecastBannerDisclaimers(lang: AppLanguage) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        listOf("forecast.disclaimer", "forecast.disclaimer.medical").forEach { key ->
            Text(
                text = AppStrings.get(key, lang),
                style = MaterialTheme.typography.bodyFinePrint,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
private fun ForecastBannerLegend(compactHeight: Boolean, lang: AppLanguage) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SeverityLegendRow(spacing = if (compactHeight) 16.dp else 20.dp) {
            ForecastLegendSeverityItem(OieSeverity.LOW, severityRangeLabel(OieSeverity.LOW, null, lang))
            ForecastLegendSeverityItem(OieSeverity.MODERATE, severityRangeLabel(OieSeverity.MODERATE, null, lang))
            ForecastLegendSeverityItem(OieSeverity.HIGH, severityRangeLabel(OieSeverity.HIGH, null, lang))
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (compactHeight) 16.dp else 20.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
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

internal fun forecastBannerDateLine(lastMeasuredDate: String?, modelRunAt: String?, lang: AppLanguage): String {
    val measured = lastMeasuredDate?.let(::bannerDisplayDate)
    val fetched = modelRunAt?.let(::bannerDisplayDate)
    return when {
        measured != null -> "${AppStrings.get("forecast.source.latestMeasuredForModel", lang)} $measured"
        fetched != null -> AppStrings.get("forecast.source.modelForecastFetched", lang).replace("{date}", fetched)
        else -> AppStrings.get("forecast.source.modelForecast", lang)
    }
}

private fun bannerDisplayDate(isoOrInstant: String): String? = try {
    DateUtils.isoToDisplay(LocalDate.parse(isoOrInstant.trim().take(ISO_DATE_LENGTH)).toString())
} catch (_: DateTimeParseException) {
    null
}

private const val ISO_DATE_LENGTH = 10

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
            modifier = Modifier.padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text = AppStrings.get("forecast.species_info.title", lang),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = forecastSpeciesInfoBody(lang),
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
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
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
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Text(
                text = OieIndicator.fromSpeciesKey(speciesKey)?.icon ?: "🌿",
                fontSize = EmojiSize.Body,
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
