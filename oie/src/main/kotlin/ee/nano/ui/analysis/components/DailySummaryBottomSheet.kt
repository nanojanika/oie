package ee.nano.ui.analysis.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.ui.oie.SeverityBadge
import ee.nano.domain.model.MedicationCohort
import ee.nano.ui.analysis.ComparisonEvidenceType
import ee.nano.ui.analysis.SelectedComparisonEvidence
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailySummaryBottomSheet(
    dayData: DailyEffectiveness?,
    onDismissRequest: () -> Unit,
    selectedEvidence: SelectedComparisonEvidence? = null,
    sheetState: SheetState = rememberModalBottomSheetState()
) {
    val lang = LocalAppLanguage.current

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        if (dayData == null) {
            Box(modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp), contentAlignment = Alignment.Center) {
                Text(text = AppStrings.get("analysis.no_data", lang))
            }
        } else {
            DailySummaryContent(dayData = dayData, selectedEvidence = selectedEvidence, lang = lang)
        }
    }
}

@Composable
private fun DailySummaryContent(
    dayData: DailyEffectiveness,
    selectedEvidence: SelectedComparisonEvidence? = null,
    lang: AppLanguage
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = DateUtils.formatFullDate(dayData.date, lang),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val oieName = dayData.dominantOie?.displayName(lang) 
                    ?: AppStrings.get("timeline.oie.none", lang)
                
                Text(
                    text = AppStrings.get("analysis.dominant_trigger_format", lang)
                        .replace("{label}", AppStrings.get("analysis.dominant_trigger", lang))
                        .replace("{value}", oieName),
                    style = MaterialTheme.typography.bodyLarge
                )
                SeverityBadge(severity = dayData.oieSeverity)
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        selectedEvidence?.contributionType(dayData.date)?.let { contributionType ->
            SelectedOieEvidenceRow(
                selectedEvidence = selectedEvidence,
                contributionType = contributionType,
                measurement = dayData.oieMeasurements[selectedEvidence.indicator],
                lang = lang
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }

        SummarySection(
            title = AppStrings.get("oie.symptoms", lang),
            items = dayData.symptoms,
            emptyText = AppStrings.get("analysis.no_symptoms_logged", lang),
            icon = { 
                Text(
                    text = "🤧", 
                    fontSize = 18.sp,
                    modifier = Modifier.padding(top = 2.dp)
                ) 
            }
        )

        SummarySection(
            title = AppStrings.get("med.title", lang),
            items = dayData.medications,
            emptyText = AppStrings.get("analysis.no_medication_logged", lang),
            icon = { 
                Icon(
                    imageVector = Icons.Default.Medication, 
                    contentDescription = null, 
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.secondary
                ) 
            }
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = AppStrings.get("analysis.disclaimer", lang),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SelectedOieEvidenceRow(
    selectedEvidence: SelectedComparisonEvidence,
    contributionType: ComparisonEvidenceType,
    measurement: Float?,
    lang: AppLanguage
) {
    val cohort = AppStrings.get(
        if (selectedEvidence.cohort == MedicationCohort.MEDICATION) {
            "analysis.effectiveness.medication_day"
        } else {
            "analysis.effectiveness.non_medication_day"
        },
        lang
    )
    val contribution = AppStrings.get(
        if (contributionType == ComparisonEvidenceType.SYMPTOM_OVERLAP) {
            "analysis.effectiveness.evidence.symptom_overlap"
        } else {
            "analysis.effectiveness.evidence.exposure_only"
        },
        lang
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = AppStrings.get("analysis.effectiveness.selected_oie", lang),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = buildString {
                append(selectedEvidence.indicator.displayName(lang))
                measurement?.let {
                    val formatted = if (it % 1f == 0f) it.toInt().toString() else it.toString()
                    append(" · $formatted ${AppStrings.get("season.unit", lang)}")
                }
                append(" · $cohort · $contribution")
            },
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

@Composable
private fun SummarySection(
    title: String,
    items: List<String>,
    emptyText: String,
    icon: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )

        if (items.isEmpty()) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items.forEach { item ->
                    if (item.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                                icon()
                            }
                            Text(
                                text = item,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DailySummaryBottomSheetFullPreview() {
    MaterialTheme {
        val sample = remember {
            DailyEffectiveness(
                date = "2026-08-10",
                dominantOie = OieIndicator.BIRCH,
                oieSeverity = OieSeverity.HIGH,
                hasSymptoms = true,
                symptoms = listOf("Aevastamine", "Pisaravool"),
                takenMedication = true,
                medications = listOf("Tsetirisiin (Zyrtec)")
            )
        }
        Surface(color = MaterialTheme.colorScheme.surface) {
            DailySummaryContent(dayData = sample, lang = AppLanguage.ET)
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DailySummaryBottomSheetEmptyPreview() {
    MaterialTheme {
        val sample = remember {
            DailyEffectiveness(
                date = "2026-08-11",
                dominantOie = null,
                oieSeverity = OieSeverity.NONE,
                hasSymptoms = false,
                symptoms = emptyList(),
                takenMedication = false,
                medications = emptyList()
            )
        }
        Surface(color = MaterialTheme.colorScheme.surface) {
            DailySummaryContent(dayData = sample, lang = AppLanguage.ET)
        }
    }
}
