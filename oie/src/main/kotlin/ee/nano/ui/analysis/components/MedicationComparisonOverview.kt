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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ee.nano.util.AppLanguage
import ee.nano.domain.model.*
import ee.nano.ui.analysis.EffectivenessTimelineUiState
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.RoundingUtils
import kotlin.math.abs

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign

@Composable
fun MedicationComparisonOverview(
    uiState: EffectivenessTimelineUiState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    var showThresholdDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = AppStrings.get("analysis.effectiveness.title", lang),
                style = MaterialTheme.typography.titleMedium
            )
            IconButton(
                onClick = { showThresholdDialog = true },
                modifier = Modifier
                    .size(48.dp)
                    .semantics {
                        contentDescription = AppStrings.get("analysis.effectiveness.info_cd", lang)
                        role = Role.Button
                    }
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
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
            is EffectivenessTimelineUiState.Success -> {
                if (uiState.analysis.timeline.isEmpty()) {
                    EmptyState(lang)
                } else {
                    uiState.analysis.oieComparisons.forEach { comparison ->
                        OieComparisonCard(
                            comparison = comparison,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
        
        Spacer(modifier = Modifier.height(8.dp))

        if (showThresholdDialog) {
            ThresholdInfoDialog(onDismiss = { showThresholdDialog = false })
        }
    }
}

@Composable
fun ThresholdInfoDialog(onDismiss: () -> Unit) {
    val lang = LocalAppLanguage.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = true)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .semantics {
                    contentDescription = AppStrings.get("analysis.effectiveness.threshold_dialog.title", lang)
                },
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = AppStrings.get("analysis.effectiveness.threshold_dialog.title", lang),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = AppStrings.get("analysis.effectiveness.threshold_dialog.body", lang),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(24.dp))
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(AppStrings.get("action.ok", lang))
                }
            }
        }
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
        val roundedRate = RoundingUtils.roundToWholePercentage(stats.rate)
        "$label: $roundedRate%, ${stats.numerator}/${stats.denominator}"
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
            val roundedRate = RoundingUtils.roundToWholePercentage(stats.rate)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "$roundedRate%",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = AppStrings.get("analysis.effectiveness.count_format", lang)
                        .replace("{numerator}", stats.numerator.toString())
                        .replace("{denominator}", stats.denominator.toString()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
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
            val diff = evidence.difference
            val roundedDiff = RoundingUtils.roundToWholePercentagePoints(diff)
            
            val sign = when {
                roundedDiff > 0 -> "+"
                roundedDiff < 0 -> "−"
                else -> ""
            }
            
            val diffText = AppStrings.get("analysis.effectiveness.diff_format", lang)
                .replace("{sign}", sign)
                .replace("{value}", abs(roundedDiff).toString())
            
            val interpretation = AppStrings.get("analysis.effectiveness.interpretation.association", lang)
            val disclaimer = AppStrings.get("analysis.effectiveness.interpretation.disclaimer", lang)

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = diffText,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics {
                        val spokenSign = when {
                            roundedDiff > 0 -> "positive"
                            roundedDiff < 0 -> "negative"
                            else -> "zero"
                        }
                        contentDescription = "$spokenSign ${abs(roundedDiff)} percentage points"
                    }
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = interpretation,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = disclaimer,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        }
        is ComparisonEvidence.Insufficient -> {
            val medicationExposed = evidence.medicationStats.denominator
            val nonMedicationExposed = evidence.nonMedicationStats.denominator
            
            val hasExposure = medicationExposed > 0 || nonMedicationExposed > 0
            
            Column(modifier = Modifier.fillMaxWidth()) {
                val label = if (hasExposure) {
                    AppStrings.get("analysis.effectiveness.insufficient_status", lang)
                } else {
                    AppStrings.get("analysis.effectiveness.no_exposure", lang)
                }
                
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                
                if (hasExposure) {
                    val medCapped = medicationExposed.coerceAtMost(MIN_EXPOSURE_DAYS)
                    val nonMedCapped = nonMedicationExposed.coerceAtMost(MIN_EXPOSURE_DAYS)
                    
                    val medLabel = AppStrings.get("analysis.effectiveness.medication_day", lang)
                    val nonMedLabel = AppStrings.get("analysis.effectiveness.non_medication_day", lang)
                    
                    val progressText = "${medLabel}: $medCapped/$MIN_EXPOSURE_DAYS · ${nonMedLabel}: $nonMedCapped/$MIN_EXPOSURE_DAYS"
                    
                    Text(
                        text = progressText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}
