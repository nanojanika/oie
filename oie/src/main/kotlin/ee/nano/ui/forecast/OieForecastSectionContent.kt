package ee.nano.ui.forecast

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.SharedContextExpandedControls
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.oie.OieCard
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OieForecastSectionContent(
    viewModel: OieForecastViewModel,
    syncViewModel: SyncViewModel,
) {
    val lang = LocalAppLanguage.current
    val state by viewModel.uiState.collectAsState()
    val activeTab by viewModel.activeTab.collectAsState()
    val selectedContext by syncViewModel.selectedContext.collectAsState()
    val ownProfile by syncViewModel.activeProfile.collectAsState()
    val linkedChildren by syncViewModel.linkedChildren.collectAsState()
    val dependents by syncViewModel.dependents.collectAsState()

    val isLandscape = rememberIsLandscape()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val headerExpanded by syncViewModel.forecastHeaderExpanded.collectAsState()

    LaunchedEffect(viewModel) {
        viewModel.loadLatestForecast()
    }

    LaunchedEffect(selectedContext.station) {
        viewModel.selectLocation(OieForecastLocation.fromStation(selectedContext.station))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
    ) {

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
                    showPerson = false,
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
            scrollBehavior = scrollBehavior
        )

        AnimatedVisibility(
            visible = headerExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            SharedContextExpandedControls(
                syncViewModel = syncViewModel,
                isLandscape = isLandscape,
                showPlace = true,
                showPerson = false,
                showDateRange = false,
                showPresets = false
            )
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
                    modifier = if (isLandscape) Modifier.height(32.dp) else Modifier,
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
                            onSelectDay = viewModel::selectDay
                        )
                    } else {
                        ValuesView(state = currentState)
                    }
                }
                is OieForecastUiState.Unavailable -> ForecastUnavailableContent(
                    reasonKey = currentState.reasonKey,
                    onRetry = viewModel::retryForecastRead
                )
                is OieForecastUiState.Error -> ForecastUnavailableContent(
                    reasonKey = currentState.messageKey,
                    isError = true,
                    onRetry = viewModel::retryForecastRead
                )
            }
        }
    }
}

@Composable
private fun ForecastDaySelector(
    selectableDays: List<OieForecastDay>,
    selectedDay: OieForecastDay,
    onSelectDay: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val isLandscape = rememberIsLandscape()
    val vPad = if (isLandscape) 10.dp else 16.dp
    val hPad = if (isLandscape) 16.dp else 20.dp

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = hPad, vertical = vPad),
            verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 8.dp)
        ) {
            Text(
                text = AppStrings.get("forecast.trends.selected_day", lang),
                style = if (isLandscape) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = forecastDayLabel(selectedDay.date, lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                fontWeight = FontWeight.Bold
            )
            Text(
                text = AppStrings.get(
                    if (selectableDays.size > 1) "forecast.trends.day_hint" else "forecast.trends.single_day_hint",
                    lang
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
            )
            if (selectableDays.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    selectableDays.forEach { day ->
                        val selected = day.date == selectedDay.date
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectDay(day.date) },
                            label = {
                                Text(
                                    text = forecastCompactDayLabel(day.date, lang),
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                labelColor = MaterialTheme.colorScheme.onSurface,
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }
        }
    }
}

private fun forecastDayLabel(date: String, lang: AppLanguage): String {
    val relative = forecastRelativeDayLabel(date, lang)
    val fullDate = DateUtils.formatDisplayDate(date, lang)
    return if (relative != null) "$relative, $fullDate" else fullDate
}

private fun forecastCompactDayLabel(date: String, lang: AppLanguage): String {
    val relative = forecastRelativeDayLabel(date, lang)
    val shortDate = DateUtils.isoToShortDisplay(date)
    return if (relative != null) "$relative · $shortDate" else shortDate
}

private fun forecastRelativeDayLabel(date: String, lang: AppLanguage): String? = when (date) {
    DateUtils.today() -> AppStrings.get("forecast.day.today", lang)
    DateUtils.daysAhead(1) -> AppStrings.get("forecast.day.tomorrow", lang)
    else -> null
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
                if (isError) {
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
private fun TrendsView(
    state: OieForecastUiState.Content,
    onSelectDay: (String) -> Unit
) {
    val lang = LocalAppLanguage.current
    val snapshot = state.snapshot
    val disclaimer = AppStrings.get("forecast.disclaimer", lang)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ForecastDaySelector(
                selectableDays = state.selectableDays,
                selectedDay = state.selectedDay,
                onSelectDay = onSelectDay
            )
        }

        if (snapshot.isStale) {
            item { StaleBanner() }
        }

        snapshot.modelRunAt?.let { modelRun ->
            item {
                BasisBanner(modelRun = modelRun)
            }
        }

        items(state.sortedSpeciesKeys) { key ->
            val measurement = state.latestMeasurements[key]
            val stats = state.stats[key]
            measurement?.let {
                OieCard(
                    measurement = it,
                    stats = stats,
                    timeLabelOverride = ""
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
    }
}

@Composable
private fun ValuesView(
    state: OieForecastUiState.Content
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            ForecastRangeNote(visibleDays = state.selectableDays.size)
        }
        items(state.selectableDays) { day ->
            ForecastDayValueCard(day = day)
        }
    }
}

@Composable
private fun ForecastRangeNote(visibleDays: Int) {
    val lang = LocalAppLanguage.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = AppStrings.get("forecast.daily_forecast", lang),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (visibleDays == 1) AppStrings.get("forecast.visible_day_info", lang)
                       else AppStrings.get("forecast.visible_days_info", lang).replace("{days}", visibleDays.toString()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.72f)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ForecastDayValueCard(
    day: OieForecastDay
) {
    val lang = LocalAppLanguage.current
    val displayDate = DateUtils.isoToDisplay(day.date)
    val readings = day.species.filter { (it.visibility != "hidden") && it.isAvailable }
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
private fun BasisBanner(modelRun: String) {
    val lang = LocalAppLanguage.current
    val formatted = DateUtils.formatIsoInstantToLocalDisplay(modelRun, lang) ?: modelRun

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
            Text(
                text = "${AppStrings.get("forecast.source.modelForecast", lang)} (${AppStrings.get("forecast.card.updated", lang)}$formatted)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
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

private fun speciesNameForKey(speciesKey: String, lang: AppLanguage): String =
    AppStrings.get("forecast.species.${speciesKey.lowercase(Locale.US)}", lang)
