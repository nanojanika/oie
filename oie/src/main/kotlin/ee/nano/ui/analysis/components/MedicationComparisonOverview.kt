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
import ee.nano.ui.analysis.ComparisonEvidenceType
import ee.nano.ui.analysis.EffectivenessTimelineUiState
import ee.nano.ui.analysis.SelectedComparisonEvidence
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.RoundingUtils
import ee.nano.ui.theme.SeverityLow
import ee.nano.ui.theme.SeverityModerate
import ee.nano.ui.theme.SeverityHigh
import ee.nano.ui.theme.SeverityVeryHigh

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextOverflow

@Composable
fun MedicationComparisonOverview(
    uiState: EffectivenessTimelineUiState,
    selectedEvidence: SelectedComparisonEvidence? = null,
    onSelectEvidence: (OieIndicator, MedicationCohort) -> Unit = { _, _ -> },
    onSelectEvidenceType: (ComparisonEvidenceType) -> Unit = {},
    onClearSelection: () -> Unit = {},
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
        }

        if (selectedEvidence != null) {
            EvidenceSelectionLegend(
                selectedType = selectedEvidence.filter,
                onSelectType = onSelectEvidenceType,
                onClear = onClearSelection,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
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
            is EffectivenessTimelineUiState.Success -> {
                if (uiState.analysis.timeline.isEmpty()) {
                    EmptyState(lang)
                } else {
                    val (comparable, insufficient) = uiState.analysis.oieComparisons.partition {
                        it.evidence is ComparisonEvidence.Comparable
                    }

                    if (comparable.isNotEmpty()) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(comparable) { comparison ->
                                OieComparisonCard(
                                    comparison = comparison,
                                    selectedEvidence = selectedEvidence,
                                    onSelectEvidence = onSelectEvidence,
                                    modifier = Modifier.width(320.dp)
                                )
                            }
                        }
                    }

                    if (insufficient.isNotEmpty()) {
                        ConsolidatedInsufficientCard(
                            insufficient = insufficient,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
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

        if (showThresholdDialog) {
            ThresholdInfoDialog(onDismiss = { showThresholdDialog = false })
        }
    }
}

@Composable
private fun EvidenceSelectionLegend(
    selectedType: ComparisonEvidenceType,
    onSelectType: (ComparisonEvidenceType) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = AppStrings.get("analysis.effectiveness.legend.title", lang),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                TextButton(
                    onClick = onClear,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .semantics {
                            role = Role.Button
                        }
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = AppStrings.get("analysis.effectiveness.action.clear", lang),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            LegendItem(
                isSelected = selectedType == ComparisonEvidenceType.SYMPTOM_OVERLAP,
                label = AppStrings.get("analysis.effectiveness.legend.overlap", lang),
                onClick = { onSelectType(ComparisonEvidenceType.SYMPTOM_OVERLAP) }
            )
            Spacer(modifier = Modifier.height(4.dp))
            LegendItem(
                isSelected = selectedType == ComparisonEvidenceType.EXPOSURE_ONLY,
                label = AppStrings.get("analysis.effectiveness.legend.exposure", lang),
                onClick = { onSelectType(ComparisonEvidenceType.EXPOSURE_ONLY) }
            )
        }
    }
}

@Composable
private fun LegendItem(
    isSelected: Boolean,
    label: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .clickable { onClick() }
            .padding(vertical = 4.dp)
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                selected = isSelected
            }
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .then(
                    if (isSelected) {
                        Modifier.background(MaterialTheme.colorScheme.primary, CircleShape)
                    } else {
                        Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    }
                )
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
        )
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
    selectedEvidence: SelectedComparisonEvidence?,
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
                isSelected = selectedEvidence?.indicator == comparison.indicator &&
                             selectedEvidence.cohort == MedicationCohort.MEDICATION,
                onSelect = { onSelectEvidence(comparison.indicator, MedicationCohort.MEDICATION) }
            )
            
            Spacer(modifier = Modifier.height(10.dp))
            
            CohortRow(
                indicator = comparison.indicator,
                stats = comparison.evidence.nonMedicationStats,
                isComparable = comparison.evidence is ComparisonEvidence.Comparable,
                isSelected = selectedEvidence?.indicator == comparison.indicator &&
                             selectedEvidence.cohort == MedicationCohort.NON_MEDICATION,
                onSelect = { onSelectEvidence(comparison.indicator, MedicationCohort.NON_MEDICATION) }
            )
            
            if (comparison.evidence is ComparisonEvidence.Comparable) {
                Spacer(modifier = Modifier.height(16.dp))
                DetailedComparisonSection(evidence = comparison.evidence)
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            ResultArea(evidence = comparison.evidence)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CohortRow(
    indicator: OieIndicator,
    stats: MedicationCohortStats,
    isComparable: Boolean,
    isSelected: Boolean,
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
    
    val selectionDescription = AppStrings.get(
        if (isSelected) "analysis.effectiveness.selection.selected" else "analysis.effectiveness.selection.not_selected",
        lang
    )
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
        append(selectionDescription)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
            .clickable { onSelect() }
            .heightIn(min = 48.dp)
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = accessibilityText
                selected = isSelected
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

        if (isSelected) {
            Text(
                text = AppStrings.get("analysis.effectiveness.selection.selected", lang),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        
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
                                text = stats.symptomCount.toString(),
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
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val medDayLabel = AppStrings.get("analysis.day_count", lang).replace("{count}", medStats.denominator.toString())
            val nonMedDayLabel = AppStrings.get("analysis.day_count", lang).replace("{count}", nonMedStats.denominator.toString())
            
            Text(
                text = "💊 " + AppStrings.get("analysis.effectiveness.medication_day", lang) + " ($medDayLabel)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.width(90.dp),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "🧪 " + AppStrings.get("analysis.effectiveness.non_medication_day", lang) + " ($nonMedDayLabel)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.width(90.dp),
                textAlign = TextAlign.Center,
                maxLines = 1,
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
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = icon, fontSize = 16.sp, modifier = Modifier.size(24.dp), textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        
        Row(horizontalArrangement = Arrangement.End) {
            Text(
                text = medCount.toString(),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(90.dp),
                textAlign = TextAlign.Center,
                color = if (medCount > nonMedCount) SeverityHigh else MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = nonMedCount.toString(),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(90.dp),
                textAlign = TextAlign.Center,
                color = if (nonMedCount > medCount) SeverityHigh else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun colorForAverage(overlapCount: Int, avg: Float): Color = when {
    overlapCount == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
    avg <= 10f  -> SeverityLow
    avg <= 100f -> SeverityModerate
    avg <= 500f -> SeverityHigh
    else        -> SeverityVeryHigh
}

@Composable
private fun ResultArea(evidence: ComparisonEvidence) {
    val lang = LocalAppLanguage.current
    when (evidence) {
        is ComparisonEvidence.Comparable -> {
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
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConsolidatedInsufficientCard(
    insufficient: List<OieComparison>,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = AppStrings.get("analysis.effectiveness.insufficient_status", lang),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = AppStrings.get("analysis.effectiveness.threshold_dialog.body", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))
            
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                insufficient.forEach { comparison ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .background(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                                RoundedCornerShape(4.dp)
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(text = comparison.indicator.icon, fontSize = 14.sp)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = comparison.indicator.displayName(lang),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}

private const val MIN_EXPOSURE_DAYS = 3
