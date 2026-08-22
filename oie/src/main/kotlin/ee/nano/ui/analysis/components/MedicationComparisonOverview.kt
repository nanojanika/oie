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
import ee.nano.util.AppLanguage
import ee.nano.domain.model.*
import ee.nano.domain.enum.OieIndicator
import ee.nano.ui.analysis.EffectivenessTimelineUiState
import ee.nano.ui.analysis.SelectedComparisonEvidence
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.RoundingUtils
import ee.nano.ui.theme.SeverityLow
import ee.nano.ui.theme.SeverityModerate
import ee.nano.ui.theme.SeverityHigh
import ee.nano.ui.theme.SeverityVeryHigh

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

private const val MIN_EXPOSURE_DAYS = 1

@Composable
fun MedicationComparisonOverview(
    uiState: EffectivenessTimelineUiState,
    onSelectEvidence: (OieIndicator, MedicationCohort) -> Unit = { _, _ -> },
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    
    val configuration = LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp.dp
    val cardWidth = if (configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
        320.dp
    } else {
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
                                    onSelectEvidence = onSelectEvidence,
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
    onSelectEvidence: (OieIndicator, MedicationCohort) -> Unit,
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

                if (comparison.evidence is ComparisonEvidence.Comparable) {
                    val medDays = comparison.evidence.medicationStats.denominator
                    val nonMedDays = comparison.evidence.nonMedicationStats.denominator
                    Text(
                        text = "$medDays vs $nonMedDays",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            CohortRow(
                indicator = comparison.indicator,
                stats = comparison.evidence.medicationStats,
                isComparable = comparison.evidence is ComparisonEvidence.Comparable,
                onSelect = { onSelectEvidence(comparison.indicator, MedicationCohort.MEDICATION) }
            )
            
            Spacer(modifier = Modifier.height(10.dp))
            
            CohortRow(
                indicator = comparison.indicator,
                stats = comparison.evidence.nonMedicationStats,
                isComparable = comparison.evidence is ComparisonEvidence.Comparable,
                onSelect = { onSelectEvidence(comparison.indicator, MedicationCohort.NON_MEDICATION) }
            )
            
            if (comparison.evidence is ComparisonEvidence.Comparable) {
                Spacer(modifier = Modifier.height(16.dp))
                DetailedComparisonSection(evidence = comparison.evidence)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CohortRow(
    indicator: OieIndicator,
    stats: MedicationCohortStats,
    isComparable: Boolean,
    onSelect: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val label = when (stats.cohort) {
        MedicationCohort.MEDICATION -> AppStrings.get("analysis.effectiveness.medication_day", lang)
        MedicationCohort.NON_MEDICATION -> AppStrings.get("analysis.effectiveness.non_medication_day", lang)
    }
    
    val displayLabel = when (stats.cohort) {
        MedicationCohort.MEDICATION -> "💊 " + AppStrings.get("analysis.effectiveness.medication_day", lang)
        MedicationCohort.NON_MEDICATION -> "🧪 " + AppStrings.get("analysis.effectiveness.non_medication_day", lang)
    }
    
    val accessibilityText = buildString {
        append("${indicator.displayName(lang)}, $label: ")
        if (isComparable) {
            val roundedRate = RoundingUtils.roundToWholePercentage(stats.rate)
            append("$roundedRate%, ")
        }
        append("${stats.numerator}/${stats.denominator}, ")
        
        if (stats.wellbeingCount > 0) {
            append("${AppStrings.get("oie.wellbeing_default", lang)}: ${stats.wellbeingCount}, ")
        }
        
        stats.symptomFrequencies.forEach { (symptom, count) ->
            val symptomName = AppStrings.translateSymptomName(symptom.nameEt, lang)
            append("$symptomName: $count, ")
        }
        
        if (!isComparable) {
            val capped = stats.denominator.coerceAtMost(MIN_EXPOSURE_DAYS)
            append("$capped/$MIN_EXPOSURE_DAYS, ")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onSelect() }
            .heightIn(min = 48.dp)
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = accessibilityText
                role = Role.Button
            },
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = displayLabel,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        
        if (isComparable) {
            val roundedRate = RoundingUtils.roundToWholePercentage(stats.rate)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$roundedRate%",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorForAverage(stats.numerator, stats.oieAvg)
                )
            }
            
            if (stats.wellbeingCount > 0 || stats.symptomCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (stats.wellbeingCount > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "❌",
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stats.wellbeingCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorForAverage(stats.wellbeingCount, stats.oieAvg)
                            )
                        }
                    }

                    if (stats.symptomCount > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "🤧",
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${stats.symptomCount} ${AppStrings.get("analysis.effectiveness.all_symptoms", lang)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorForAverage(stats.symptomCount, stats.oieAvg)
                            )
                        }
                    }
                }
            }
        } else {
            val roundedRate = RoundingUtils.roundToWholePercentage(stats.rate)
            Text(
                text = "$roundedRate%",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = colorForAverage(stats.numerator, stats.oieAvg)
            )
        }
    }
}

@Composable
private fun DetailedComparisonSection(evidence: ComparisonEvidence.Comparable) {
    val lang = LocalAppLanguage.current
    
    val medStats = evidence.medicationStats
    val nonMedStats = evidence.nonMedicationStats
    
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
            
            Spacer(modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Spacer(modifier = Modifier.weight(0.5f))
            
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "💊 " + AppStrings.get("analysis.effectiveness.medication_day", lang) + " ($medDayLabel)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.weight(0.25f),
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "🧪 " + AppStrings.get("analysis.effectiveness.non_medication_day", lang) + " ($nonMedDayLabel)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.weight(0.25f),
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (medStats.wellbeingCount > 0 || nonMedStats.wellbeingCount > 0) {
            ComparisonItemRow(
                icon = "❌",
                name = AppStrings.get("oie.wellbeing_default", lang),
                medCount = medStats.wellbeingCount,
                nonMedCount = nonMedStats.wellbeingCount
            )
            
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp, horizontal = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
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
                nonMedCount = nonMedCount
            )
        }
    }
}

@Composable
private fun ComparisonItemRow(
    icon: String,
    name: String,
    medCount: Int,
    nonMedCount: Int
) {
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
        Text(
            text = medCount.toString(),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(0.25f),
            textAlign = TextAlign.Center,
            color = if (medCount > nonMedCount) SeverityHigh else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = nonMedCount.toString(),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(0.25f),
            textAlign = TextAlign.Center,
            color = if (nonMedCount > medCount) SeverityHigh else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun colorForAverage(overlapCount: Int, avg: Float): Color = when {
    overlapCount == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
    avg <= 10f  -> ee.nano.ui.theme.SeverityLow
    avg <= 100f -> ee.nano.ui.theme.SeverityModerate
    avg <= 500f -> ee.nano.ui.theme.SeverityHigh
    else        -> ee.nano.ui.theme.SeverityVeryHigh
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
