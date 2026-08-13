package ee.nano.ui.analysis.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.model.*
import ee.nano.ui.analysis.EffectivenessTimelineUiState
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import kotlin.math.roundToInt

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

@Composable
fun MedicationComparisonOverview(
    uiState: EffectivenessTimelineUiState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = AppStrings.get("analysis.effectiveness.title", lang),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        
        when (uiState) {
            is EffectivenessTimelineUiState.Loading -> {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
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
            is EffectivenessTimelineUiState.Success -> {
                uiState.analysis.oieComparisons.forEach { comparison ->
                    OieComparisonCard(
                        comparison = comparison,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
        }
        
        Spacer(modifier = Modifier.height(8.dp))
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = comparison.indicator.icon, fontSize = 20.sp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = comparison.indicator.displayName(lang),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            CohortRow(
                stats = comparison.evidence.medicationStats,
                isComparable = comparison.evidence is ComparisonEvidence.Comparable
            )
            
            Spacer(modifier = Modifier.height(10.dp))
            
            CohortRow(
                stats = comparison.evidence.nonMedicationStats,
                isComparable = comparison.evidence is ComparisonEvidence.Comparable
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            ResultArea(evidence = comparison.evidence)
        }
    }
}

@Composable
private fun CohortRow(
    stats: MedicationCohortStats,
    isComparable: Boolean
) {
    val lang = LocalAppLanguage.current
    val label = when (stats.cohort) {
        MedicationCohort.MEDICATION -> AppStrings.get("analysis.effectiveness.medication_day", lang)
        MedicationCohort.NON_MEDICATION -> AppStrings.get("analysis.effectiveness.non_medication_day", lang)
    }
    
    val accessibilityText = if (isComparable) {
        "$label: ${(stats.rate * 100).roundToInt()}%, ${stats.numerator}/${stats.denominator}"
    } else {
        val capped = stats.denominator.coerceAtMost(MIN_EXPOSURE_DAYS)
        "$label: $capped/$MIN_EXPOSURE_DAYS"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = accessibilityText
            },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        
        if (isComparable) {
            Text(
                text = "${(stats.rate * 100).roundToInt()}%",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
        } else {
            val capped = stats.denominator.coerceAtMost(MIN_EXPOSURE_DAYS)
            Text(
                text = AppStrings.get("analysis.effectiveness.progress_format", lang)
                    .replace("{current}", capped.toString())
                    .replace("{total}", MIN_EXPOSURE_DAYS.toString()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ResultArea(evidence: ComparisonEvidence) {
    val lang = LocalAppLanguage.current
    when (evidence) {
        is ComparisonEvidence.Comparable -> {
            val diff = evidence.differencePercentagePoints
            val text = when {
                diff > 0 -> AppStrings.get("analysis.effectiveness.diff_less", lang).replace("{value}", diff.toString())
                diff < 0 -> AppStrings.get("analysis.effectiveness.diff_more", lang).replace("{value}", (-diff).toString())
                else -> AppStrings.get("analysis.effectiveness.diff_same", lang)
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = if (diff >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        }
        is ComparisonEvidence.Insufficient -> {
            val hasExposure = evidence.medicationStats.denominator > 0 || evidence.nonMedicationStats.denominator > 0
            val label = if (hasExposure) {
                AppStrings.get("analysis.effectiveness.insufficient_data", lang)
            } else {
                AppStrings.get("analysis.effectiveness.no_exposure_days", lang)
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }
    }
}
