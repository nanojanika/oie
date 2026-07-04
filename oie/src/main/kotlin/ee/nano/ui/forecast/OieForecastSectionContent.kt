package ee.nano.ui.forecast

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.enum.ActiveTab
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.enum.OieForecastRiskLevel
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieForecastSpecies
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.SharedContextExpandedControls
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OieForecastSectionContent(
    viewModel: OieForecastViewModel,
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

    val isLandscape = rememberIsLandscape()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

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
            SharedContextExpandedControls(
                syncViewModel = syncViewModel,
                isLandscape = isLandscape,
                showPlace = true
            )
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
                            onDaySelected = viewModel::selectDay,
                            onOpenSpeciesDetail = viewModel::openSpeciesDetail,
                            onOpenMeasuredOie = onOpenMeasuredOie
                        )
                    } else {
                        ValuesView(
                            state = currentState,
                            onDaySelected = { date ->
                                viewModel.selectDay(date)
                                viewModel.setTab(ActiveTab.CURRENT)
                            }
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

    (state as? OieForecastUiState.Content)?.selectedSpeciesDetail?.let { species ->
        ForecastSpeciesDetailSheet(
            species = species,
            snapshot = (state as OieForecastUiState.Content).snapshot,
            day = (state as OieForecastUiState.Content).selectedDay,
            onDismiss = viewModel::closeSpeciesDetail
        )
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
    onDaySelected: (String) -> Unit,
    onOpenSpeciesDetail: (String) -> Unit,
    onOpenMeasuredOie: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val snapshot = state.snapshot
    val day = state.selectedDay
    val disclaimer = AppStrings.get("forecast.disclaimer", lang)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (snapshot.isStale) {
            item { StaleBanner() }
        }
        item {
            ForecastDaySelector(
                days = state.selectableDays,
                selectedDate = day.date,
                snapshot = snapshot,
                onDaySelected = onDaySelected
            )
        }
        item {
            ForecastSummaryCard(
                snapshot = snapshot,
                day = day,
                onOpenSpeciesDetail = onOpenSpeciesDetail
            )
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
    onDaySelected: (String) -> Unit
) {
    val lang = LocalAppLanguage.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = AppStrings.get("forecast.day.selector", lang),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
        items(state.selectableDays) { day ->
            ForecastDayCard(
                day = day,
                snapshot = state.snapshot,
                onClick = { onDaySelected(day.date) }
            )
        }
    }
}

@Composable
private fun ForecastDayCard(
    day: OieForecastDay,
    snapshot: OieForecastSnapshot,
    onClick: () -> Unit
) {
    val lang = LocalAppLanguage.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = dayLabel(day.date, snapshot, lang),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = day.date,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                day.species
                    .filter { it.visibility != "hidden" && it.isAvailable }
                    .take(4)
                    .forEach { species ->
                        RiskBadgeSmall(species.riskLevel)
                    }
            }
        }
    }
}

@Composable
private fun RiskBadgeSmall(riskLevel: OieForecastRiskLevel) {
    val colors = when (riskLevel) {
        OieForecastRiskLevel.NONE -> MaterialTheme.colorScheme.secondaryContainer
        OieForecastRiskLevel.LOW -> MaterialTheme.colorScheme.primaryContainer
        OieForecastRiskLevel.MODERATE -> MaterialTheme.colorScheme.tertiaryContainer
        OieForecastRiskLevel.HIGH,
        OieForecastRiskLevel.VERY_HIGH -> MaterialTheme.colorScheme.errorContainer
        OieForecastRiskLevel.UNKNOWN -> MaterialTheme.colorScheme.surfaceVariant
    }
    Surface(
        modifier = Modifier.size(12.dp),
        shape = RoundedCornerShape(2.dp),
        color = colors
    ) {}
}

@Composable
private fun ForecastDaySelector(
    days: List<OieForecastDay>,
    selectedDate: String,
    snapshot: OieForecastSnapshot,
    onDaySelected: (String) -> Unit
) {
    val lang = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = AppStrings.get("forecast.day.selector", lang),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            days.forEach { day ->
                FilterChip(
                    selected = day.date == selectedDate,
                    onClick = { onDaySelected(day.date) },
                    label = { Text(dayLabel(day.date, snapshot, lang)) }
                )
            }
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
private fun ForecastSummaryCard(
    snapshot: OieForecastSnapshot,
    day: OieForecastDay,
    onOpenSpeciesDetail: (String) -> Unit
) {
    val lang = LocalAppLanguage.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = dayLabel(day.date, snapshot, lang),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = formatForecastTime(day.date, lang),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AssistChip(
                    onClick = {},
                    label = {
                        Text(
                            if (snapshot.isStale) {
                                AppStrings.get("forecast.stale.title", lang)
                            } else {
                                AppStrings.get("forecast.fresh", lang)
                            }
                        )
                    }
                )
            }

            day.species.filter { it.visibility != "hidden" }.forEach { species ->
                ForecastSpeciesRow(
                    species = species,
                    onOpenDetail = { onOpenSpeciesDetail(species.speciesKey) }
                )
            }

            MetadataSection(snapshot, lang)
        }
    }
}

@Composable
private fun MetadataSection(snapshot: OieForecastSnapshot, lang: AppLanguage) {
    Column(
        modifier = Modifier.padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        MetadataRow(AppStrings.get("forecast.source", lang), snapshot.source)
        MetadataRow(AppStrings.get("forecast.freshness.updated", lang), snapshot.updatedAt ?: AppStrings.get("forecast.value.unavailable", lang))
    }
}

@Composable
private fun MetadataRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun ForecastSpeciesRow(
    species: OieForecastSpecies,
    onOpenDetail: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val label = species.localizedLabel(lang)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .semantics {
                contentDescription = AppStrings.get("forecast.accessibility.openDetail", lang)
            }
            .clickable(onClick = onOpenDetail),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(species.icon(), fontSize = 22.sp)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = AppStrings.get("forecast.label.forecasted", lang),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!species.isAvailable) {
                        Text(
                            text = AppStrings.get("forecast.unavailable.source_species", lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        species.value?.let { value ->
                            Text(
                                text = concentrationText(value, species.unit, lang),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            RiskBadge(species.riskLevel)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForecastSpeciesDetailSheet(
    species: OieForecastSpecies,
    snapshot: OieForecastSnapshot,
    day: OieForecastDay,
    onDismiss: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun closeSheet() {
        scope.launch {
            sheetState.hide()
            onDismiss()
        }
    }

    BackHandler(onBack = { closeSheet() })

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = AppStrings.get("forecast.species.detailTitle", lang),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(species.icon(), fontSize = 24.sp)
                        Text(
                            text = species.localizedLabel(lang),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                IconButton(
                    modifier = Modifier.size(48.dp),
                    onClick = { closeSheet() }
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = AppStrings.get("forecast.species.closeDetail", lang)
                    )
                }
            }
            RiskBadge(species.riskLevel)
            DetailRow(AppStrings.get("forecast.concentration", lang), species.concentrationDetail(lang))
            species.trend?.let {
                DetailRow(AppStrings.get("forecast.trend", lang), it)
            }
            DetailRow(
                AppStrings.get("forecast.validity", lang),
                listOfNotNull(day.validFrom, day.validTo).joinToString(" - ").ifBlank {
                    AppStrings.get("forecast.value.unavailable", lang)
                }
            )
            DetailRow(
                AppStrings.get("forecast.freshness.state", lang),
                if (snapshot.isStale) AppStrings.get("forecast.stale.title", lang) else AppStrings.get("forecast.fresh", lang)
            )
            DetailRow(AppStrings.get("forecast.source", lang), snapshot.source)
            Text(
                text = AppStrings.get("forecast.source.modelForecast", lang),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = AppStrings.get("forecast.disclaimer", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

@Composable
private fun RiskBadge(riskLevel: OieForecastRiskLevel) {
    val lang = LocalAppLanguage.current
    val colors = when (riskLevel) {
        OieForecastRiskLevel.NONE -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        OieForecastRiskLevel.LOW -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        OieForecastRiskLevel.MODERATE -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        OieForecastRiskLevel.HIGH,
        OieForecastRiskLevel.VERY_HIGH -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        OieForecastRiskLevel.UNKNOWN -> MaterialTheme.colorScheme.surface to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = colors.first
    ) {
        Text(
            text = AppStrings.get(riskLevel.labelKey, lang),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = colors.second,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private fun concentrationText(value: Double, unit: String?, lang: AppLanguage): String =
    "${AppStrings.get("forecast.concentration", lang)}: ${String.format(Locale.US, "%.1f", value)} ${unit.orEmpty()}".trim()

private fun OieForecastSpecies.concentrationDetail(lang: AppLanguage): String =
    if (isAvailable && value != null) {
        "${String.format(Locale.US, "%.1f", value)} ${unit.orEmpty()}".trim()
    } else {
        AppStrings.get("forecast.species.concentrationUnavailable", lang)
    }

private fun OieForecastSpecies.localizedLabel(lang: AppLanguage): String =
    if (lang == AppLanguage.EN) labelEn else labelEt

private fun speciesNameForKey(speciesKey: String, lang: AppLanguage): String =
    AppStrings.get("forecast.species.${speciesKey.lowercase(Locale.US)}", lang)

private fun dayLabel(date: String, snapshot: OieForecastSnapshot, lang: AppLanguage): String {
    val today = snapshot.generatedAt?.take(10) ?: snapshot.validFrom?.take(10) ?: snapshot.days.firstOrNull()?.date
    val tomorrow = today?.let(::nextDateString)
    return when (date) {
        today -> AppStrings.get("forecast.day.today", lang)
        tomorrow -> AppStrings.get("forecast.day.tomorrow", lang)
        else -> date
    }
}

private fun formatForecastTime(dateIso: String, lang: AppLanguage): String = try {
    val inputFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val outputFmtEt = SimpleDateFormat("d. MMMM", Locale("et"))
    val outputFmtEn = SimpleDateFormat("MMMM d", Locale.US)
    val date = inputFmt.parse(dateIso)
    val fmt = if (lang == AppLanguage.EN) outputFmtEn else outputFmtEt
    if (date != null) "${AppStrings.get("season.measured", lang)}${fmt.format(date)}" else dateIso
} catch (_: Exception) { dateIso }

private fun nextDateString(date: String): String {
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    val parsed = format.parse(date) ?: return date
    val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
        time = parsed
        add(Calendar.DAY_OF_YEAR, 1)
    }
    return format.format(calendar.time)
}
