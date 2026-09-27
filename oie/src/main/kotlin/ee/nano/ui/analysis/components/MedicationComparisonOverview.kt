package ee.nano.ui.analysis.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.util.AppLanguage
import ee.nano.domain.model.*
import ee.nano.domain.enum.OieIndicator
import ee.nano.ui.analysis.EffectivenessTimelineUiState
import ee.nano.ui.analysis.SelectedComparisonEvidence
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.common.rememberWindowSizeClass
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.RoundingUtils
import ee.nano.ui.theme.SeverityLow
import ee.nano.ui.theme.SeverityModerate
import ee.nano.ui.theme.SeverityHigh
import ee.nano.ui.theme.SeverityVeryHigh
import ee.nano.ui.theme.subtleDivider

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextOverflow
import ee.nano.domain.enum.WindowSizeClass


@Composable
fun MedicationComparisonOverview(
    uiState: EffectivenessTimelineUiState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    
    val isLandscape = rememberIsLandscape()
    val sizeClass = rememberWindowSizeClass()
    val cardWidth = if (isLandscape || sizeClass != WindowSizeClass.COMPACT) {
        320.dp
    } else {
        val configuration = LocalConfiguration.current
        val screenWidth = configuration.screenWidthDp.dp
        (screenWidth * 0.85f).coerceAtMost(320.dp)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = AppStrings.get("analysis.effectiveness.title", lang),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        when (uiState) {
            is EffectivenessTimelineUiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp)
                        .semantics {
                            contentDescription = AppStrings.get("loading", lang)
                        }, 
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
            is EffectivenessTimelineUiState.Error -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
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
            is EffectivenessTimelineUiState.RangeTooLong -> {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = AppStrings.get("timeline.error.range_too_long", lang),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            is EffectivenessTimelineUiState.Success -> {
                if (uiState.analysis.timeline.isEmpty()) {
                    EmptyState(lang)
                } else {
                    val allComparisons = uiState.analysis.oieComparisons.filter { comparison ->
                        val evidence = comparison.evidence
                        evidence.medicationStats.denominator > 0 || evidence.nonMedicationStats.denominator > 0
                    }

                    if (allComparisons.isNotEmpty()) {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalFadingEdges(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(allComparisons) { comparison ->
                                OieComparisonCard(
                                    comparison = comparison,
                                    modifier = Modifier.width(cardWidth)
                                )
                            }
                        }
                    }

                    if (uiState.analysis.oieComparisons.isNotEmpty()) {
                        Text(
                            text = AppStrings.get("analysis.effectiveness.interpretation.disclaimer", lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier
                                .padding(horizontal = 24.dp, vertical = 12.dp)
                                .fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
        
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun EmptyState(lang: AppLanguage) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "${AppStrings.get("analysis.effectiveness.not_ready.title", lang)}. ${AppStrings.get("analysis.effectiveness.not_ready.body", lang)}"
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = AppStrings.get("analysis.effectiveness.not_ready.title", lang),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = AppStrings.get("analysis.effectiveness.not_ready.body", lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun OieComparisonCard(
    comparison: OieComparison,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = comparison.indicator.icon, fontSize = 20.sp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = comparison.indicator.displayName(lang),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            
            if (comparison.evidence is ComparisonEvidence.Comparable) {
                Spacer(modifier = Modifier.height(16.dp))
                DetailedComparisonSection(evidence = comparison.evidence)
            }
        }
    }
}



@Composable
private fun DetailedComparisonSection(evidence: ComparisonEvidence.Comparable) {
    val lang = LocalAppLanguage.current
    
    val medStats = evidence.medicationStats
    val nonMedStats = evidence.nonMedicationStats
    
    val medDenominator = medStats.denominator
    val nonMedDenominator = nonMedStats.denominator

    val medSymptoms = medStats.symptomFrequencies.associateBy { it.first.id }
    val nonMedSymptoms = nonMedStats.symptomFrequencies.associateBy { it.first.id }
    
    val allSymptomIds = (medSymptoms.keys + nonMedSymptoms.keys).toList()
    val allSymptoms = allSymptomIds.mapNotNull { id ->
        (medSymptoms[id] ?: nonMedSymptoms[id])?.first
    }.distinctBy { it.id }.sortedBy { it.nameEt }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = AppStrings.get("analysis.effectiveness.detailed_overview", lang),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val medDayLabel = AppStrings.get("analysis.day_count", lang).replace("{count}", medStats.denominator.toString())
            val nonMedDayLabel = AppStrings.get("analysis.day_count", lang).replace("{count}", nonMedStats.denominator.toString())
            val medRatePercent = if (medDenominator > 0) RoundingUtils.roundToWholePercentage(medStats.rate) else 0
            val nonMedRatePercent = if (nonMedDenominator > 0) RoundingUtils.roundToWholePercentage(nonMedStats.rate) else 0

            Spacer(modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Spacer(modifier = Modifier.weight(0.5f))
            
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(0.25f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "💊 " + AppStrings.get("analysis.effectiveness.medication_day", lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "($medDayLabel, $medRatePercent%)",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(0.25f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "🧪 " + AppStrings.get("analysis.effectiveness.non_medication_day", lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "($nonMedDayLabel, $nonMedRatePercent%)",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Spacer(modifier = Modifier.weight(0.5f))

            val unit = AppStrings.get("season.unit", lang)
            
            Text(
                text = if (medDenominator > 0) {
                    AppStrings.get("analysis.effectiveness.avg_oie", lang)
                        .replace("{value}", ee.nano.ui.analysis.formatOieAverage(medStats.oieAvg, lang))
                        .replace("{unit}", unit)
                } else "-",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.weight(0.25f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            
            Spacer(modifier = Modifier.width(4.dp))
            
            Text(
                text = if (nonMedDenominator > 0) {
                    AppStrings.get("analysis.effectiveness.avg_oie", lang)
                        .replace("{value}", ee.nano.ui.analysis.formatOieAverage(nonMedStats.oieAvg, lang))
                        .replace("{unit}", unit)
                } else "-",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.weight(0.25f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        if (medStats.markedDayCount > 0 || nonMedStats.markedDayCount > 0) {
            ComparisonItemRow(
                icon = MARKED_DAY_ICON,
                name = AppStrings.get("oie.marked_day_default", lang),
                medCount = medStats.markedDayCount,
                medDenominator = medDenominator,
                nonMedCount = nonMedStats.markedDayCount,
                nonMedDenominator = nonMedDenominator
            )
            
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp, horizontal = 12.dp),
                color = MaterialTheme.colorScheme.subtleDivider,
                thickness = 0.5.dp
            )
        }
        
        allSymptoms.forEach { symptom ->
            val medCount = medSymptoms[symptom.id]?.second ?: 0
            val nonMedCount = nonMedSymptoms[symptom.id]?.second ?: 0
            ComparisonItemRow(
                icon = symptom.icon,
                name = AppStrings.translateSymptomName(symptom.nameEt, lang),
                medCount = medCount,
                medDenominator = medDenominator,
                nonMedCount = nonMedCount,
                nonMedDenominator = nonMedDenominator
            )
        }
    }
}

@Composable
private fun ComparisonItemRow(
    icon: String,
    name: String,
    medCount: Int,
    medDenominator: Int,
    nonMedCount: Int,
    nonMedDenominator: Int
) {
    val medPercent = if (medDenominator > 0) {
        RoundingUtils.roundToWholePercentage(medCount.toFloat() / medDenominator)
    } else 0
    val nonMedPercent = if (nonMedDenominator > 0) {
        RoundingUtils.roundToWholePercentage(nonMedCount.toFloat() / nonMedDenominator)
    } else 0

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = icon, fontSize = 16.sp, modifier = Modifier.size(24.dp), textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(0.5f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        
        Spacer(modifier = Modifier.width(4.dp))
        Column(modifier = Modifier.weight(0.25f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = medCount.toString(),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = if (medCount > nonMedCount && medDenominator > 0 && nonMedDenominator > 0) SeverityHigh else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (medDenominator > 0) {
                Text(
                    text = "($medPercent%)",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        }
        Spacer(modifier = Modifier.width(4.dp))
        Column(modifier = Modifier.weight(0.25f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = nonMedCount.toString(),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = if (nonMedCount > medCount && medDenominator > 0 && nonMedDenominator > 0) SeverityHigh else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (nonMedDenominator > 0) {
                Text(
                    text = "($nonMedPercent%)",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        }
    }
}



@Composable
private fun Modifier.horizontalFadingEdges() = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val edgeWidth = 32.dp.toPx()
        val width = size.width
        
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, Color.Black),
                startX = 0f,
                endX = edgeWidth
            ),
            blendMode = BlendMode.DstIn
        )
        
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Black, Color.Transparent),
                startX = width - edgeWidth,
                endX = width
            ),
            blendMode = BlendMode.DstIn
        )
    }
