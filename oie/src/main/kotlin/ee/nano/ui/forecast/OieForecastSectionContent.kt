package ee.nano.ui.forecast

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.OieForecastRiskLevel
import ee.nano.domain.model.OieForecastDay
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieForecastSpecies
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import java.util.Locale

@Composable
fun OieForecastSectionContent(
    viewModel: OieForecastViewModel,
    onOpenMeasuredOie: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val lang = LocalAppLanguage.current

    LaunchedEffect(viewModel) {
        viewModel.loadLatestForecast()
    }

    when (val currentState = state) {
        OieForecastUiState.Loading -> ForecastLoadingContent(AppStrings.get("forecast.loading", lang))
        is OieForecastUiState.Content -> ForecastContent(
            state = currentState,
            onOpenMeasuredOie = onOpenMeasuredOie
        )
        is OieForecastUiState.Unavailable -> ForecastUnavailableContent(
            title = AppStrings.get("forecast.title", lang),
            source = AppStrings.get("forecast.source.pending", lang),
            emptyTitle = AppStrings.get("forecast.empty.title", lang),
            emptyBody = AppStrings.get(currentState.reasonKey, lang),
            retryText = AppStrings.get("forecast.retry", lang),
            measuredText = AppStrings.get("forecast.open_measured", lang),
            onRetry = viewModel::retryForecastRead,
            onOpenMeasuredOie = onOpenMeasuredOie
        )
        is OieForecastUiState.Error -> ForecastUnavailableContent(
            title = AppStrings.get("forecast.title", lang),
            source = AppStrings.get("forecast.source.pending", lang),
            emptyTitle = AppStrings.get("error.title", lang),
            emptyBody = AppStrings.get(currentState.messageKey, lang),
            retryText = AppStrings.get("forecast.retry", lang),
            measuredText = AppStrings.get("forecast.open_measured", lang),
            onRetry = viewModel::retryForecastRead,
            onOpenMeasuredOie = onOpenMeasuredOie
        )
    }
}

@Composable
private fun ForecastLoadingContent(message: String) {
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
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ForecastUnavailableContent(
    title: String,
    source: String,
    emptyTitle: String,
    emptyBody: String,
    retryText: String,
    measuredText: String,
    onRetry: () -> Unit,
    onOpenMeasuredOie: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold
        )
        AssistChip(
            onClick = {},
            label = { Text(source) }
        )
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
                    text = emptyTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = emptyBody,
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
                        Text(retryText)
                    }
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onOpenMeasuredOie
                    ) {
                        Text(measuredText)
                    }
                }
            }
        }
    }
}

@Composable
private fun ForecastContent(
    state: OieForecastUiState.Content,
    onOpenMeasuredOie: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val snapshot = state.snapshot
    val day = state.selectedDay
    val disclaimer = if (lang == AppLanguage.EN) {
        snapshot.disclaimerEn ?: AppStrings.get("forecast.disclaimer", lang)
    } else {
        snapshot.disclaimerEt ?: AppStrings.get("forecast.disclaimer", lang)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = AppStrings.get("forecast.title", lang),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold
        )
        if (snapshot.isStale) {
            StaleBanner()
        }
        ForecastSummaryCard(snapshot, day)
        Text(
            text = disclaimer,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(onClick = onOpenMeasuredOie) {
            Text(AppStrings.get("forecast.open_measured", lang))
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
    day: OieForecastDay
) {
    val lang = LocalAppLanguage.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetadataRow(AppStrings.get("forecast.location", lang), snapshot.locationName)
            MetadataRow(AppStrings.get("forecast.selected_day", lang), day.date)
            MetadataRow(
                AppStrings.get("forecast.validity", lang),
                listOfNotNull(day.validFrom, day.validTo).joinToString(" - ").ifBlank { "-" }
            )
            MetadataRow(AppStrings.get("forecast.generated", lang), snapshot.generatedAt ?: "-")
            MetadataRow(AppStrings.get("forecast.source", lang), snapshot.source)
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
            day.species.filter { it.visibility != "hidden" }.forEach { species ->
                ForecastSpeciesRow(species)
            }
        }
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
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun ForecastSpeciesRow(species: OieForecastSpecies) {
    val lang = LocalAppLanguage.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = if (lang == AppLanguage.EN) species.labelEn else species.labelEt,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = species.forecastLabel ?: AppStrings.get("forecast.predicted", lang),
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
                            text = "${AppStrings.get("forecast.concentration", lang)}: ${String.format(Locale.US, "%.1f", value)} ${species.unit.orEmpty()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            RiskBadge(species.riskLevel)
        }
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
