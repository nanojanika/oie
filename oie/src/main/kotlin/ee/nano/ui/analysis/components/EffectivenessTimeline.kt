package ee.nano.ui.analysis.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.ui.analysis.EffectivenessTimelineUiState
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@Composable
fun EffectivenessTimeline(
    uiState: EffectivenessTimelineUiState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onDayClick: (DailyEffectiveness) -> Unit = {}
) {
    val lang = LocalAppLanguage.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 120.dp),
        contentAlignment = Alignment.Center
    ) {
        when (uiState) {
            is EffectivenessTimelineUiState.Loading -> {
                CircularProgressIndicator()
            }
            is EffectivenessTimelineUiState.Error -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = AppStrings.get("timeline.error", lang),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    TextButton(onClick = onRetry) {
                        Text(AppStrings.get("timeline.retry", lang))
                    }
                }
            }
            is EffectivenessTimelineUiState.Success -> {
                if (uiState.timeline.isEmpty()) {
                    Text(
                        text = AppStrings.get("timeline.empty", lang),
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    LazyRow(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(
                            items = uiState.timeline,
                            key = { it.date }
                        ) { day ->
                            PlaceholderTimelineColumn(day, onDayClick)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlaceholderTimelineColumn(
    day: DailyEffectiveness,
    onClick: (DailyEffectiveness) -> Unit
) {
    val dayLabel = day.date.substringAfterLast('-', day.date).take(2)

    Column(
        modifier = Modifier
            .width(60.dp)
            .fillMaxHeight()
            .clickable { onClick(day) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = dayLabel, style = MaterialTheme.typography.labelSmall)
        Box(
            modifier = Modifier
                .size(40.dp)
                .padding(4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(text = if (day.hasSymptoms) "⚠️" else "✅")
        }
    }
}
