package ee.nano.ui.analysis.components

import androidx.compose.material3.MaterialTheme
import ee.nano.ui.theme.symptomMark
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import ee.nano.domain.analysis.OverlapFilter
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.DoseGroup
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.pollen.SeverityBadge
import ee.nano.domain.model.MedicationCohort
import ee.nano.ui.analysis.SelectedComparisonEvidence
import ee.nano.ui.analysis.isExposed
import ee.nano.ui.analysis.isOverlap
import ee.nano.ui.common.LanguageSwitcher
import ee.nano.ui.theme.AppIcons
import ee.nano.ui.theme.subtleDivider
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.sheetContainer
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailySummaryBottomSheet(
    timeline: List<DailyEffectiveness>,
    initialDate: String?,
    onDismissRequest: () -> Unit,
    onLanguageChanged: (AppLanguage) -> Unit,
    selectedEvidence: SelectedComparisonEvidence? = null,
    filter: OverlapFilter = OverlapFilter(),
    sheetState: SheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded),
    )
) {
    val lang = LocalAppLanguage.current

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.sheetContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        if (timeline.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing.xxl),
                contentAlignment = Alignment.Center
            ) {
                Text(text = AppStrings.get("analysis.no_data", lang))
            }
        } else {
            val initialPage = remember(timeline, initialDate) {
                timeline.indexOfFirst { it.date == initialDate }.coerceAtLeast(0)
            }
            val pagerState = rememberPagerState(initialPage = initialPage) { timeline.size }

            Column(modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg)) {
                    LanguageSwitcher(
                        onLanguageChanged = onLanguageChanged,
                        modifier = Modifier.align(Alignment.CenterEnd)
                    )
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    key = { index -> timeline.getOrNull(index)?.date ?: "page-$index" }
                ) { page ->
                    DailySummaryContent(
                        dayData = timeline[page],
                        selectedEvidence = selectedEvidence,
                        comparedAs = dayComparedText(timeline[page], filter, lang),
                        lang = lang
                    )
                }
            }
        }
    }
}

internal fun dailySummaryPollenValue(dayData: DailyEffectiveness, lang: AppLanguage): String = when {
    dayData.isPollenUnknown -> AppStrings.get("timeline.pollen.unavailable_value", lang)
    else -> dayData.dominantPollen?.displayName(lang) ?: AppStrings.get("timeline.pollen.none", lang)
}

internal fun dayComparedText(dayData: DailyEffectiveness, filter: OverlapFilter, lang: AppLanguage): String? {
    if (filter.everyCourse || dayData.isPollenUnknown || !dayData.shown.isCompared) return null
    val key = when (dayData.shown.doses.group) {
        DoseGroup.CHOSEN -> "analysis.day_compared.with"
        DoseGroup.NONE -> "analysis.day_compared.without"
        DoseGroup.OTHER_ONLY -> "analysis.day_compared.left_out"
    }
    return AppStrings.get(key, lang)
}

internal fun dailySummaryMedicationLabel(record: MedicationRecord, lang: AppLanguage): String =
    AppStrings.translateMedicationName(record.name, lang, record.isCustom)

internal fun dailySummaryNoDoseText(dayData: DailyEffectiveness, lang: AppLanguage): String =
    if (dayData.runningMedications.isEmpty()) {
        AppStrings.get("analysis.no_medication_scheduled", lang)
    } else {
        AppStrings.get("analysis.medication_course_no_dose", lang)
            .replace("{names}", dayData.runningMedications.joinToString(", ") { dailySummaryMedicationLabel(it, lang) })
    }

@Composable
private fun DailySummaryContent(
    dayData: DailyEffectiveness,
    selectedEvidence: SelectedComparisonEvidence? = null,
    comparedAs: String? = null,
    lang: AppLanguage
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg)
            .padding(bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(
                text = DateUtils.formatFullDate(dayData.date, lang),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                val pollenName = dailySummaryPollenValue(dayData, lang)

                Text(
                    text = AppStrings.get("analysis.dominant_trigger_format", lang)
                        .replace("{label}", AppStrings.get("analysis.dominant_trigger", lang))
                        .replace("{value}", pollenName),
                    style = MaterialTheme.typography.bodyLarge
                )
                if (!dayData.isPollenUnknown) {
                    SeverityBadge(severity = dayData.pollenSeverity)
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.subtleDivider)

        selectedEvidence?.let { evidence ->
            val isOverlap = evidence.isOverlap(dayData.date)
            val isExposed = evidence.isExposed(dayData.date)

            if (isOverlap || isExposed) {
                SelectedPollenEvidenceRow(
                    selectedEvidence = evidence,
                    isOverlap = isOverlap,
                    isExposed = isExposed,
                    measurement = dayData.pollenMeasurements[evidence.indicator],
                    lang = lang
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.subtleDivider)
            }
        }

        if (dayData.hasMarkedDay) {
            SummarySection(
                title = AppStrings.get("pollen.marked_day_default", lang),
                items = listOf(AppStrings.get("pollen.marked_day_default", lang)),
                emptyText = "",
                iconProvider = {
                    Text(
                        text = MARKED_DAY_ICON,
                        color = MaterialTheme.colorScheme.symptomMark,
                        fontSize = EmojiSize.Row,
                        modifier = Modifier.padding(top = Spacing.xxs)
                    )
                },
                labelProvider = { it }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.subtleDivider)
        }

        SummarySection(
            title = AppStrings.get("pollen.symptoms", lang),
            items = dayData.symptoms,
            emptyText = AppStrings.get("analysis.no_symptoms_logged", lang),
            iconProvider = { symptom ->
                Text(
                    text = symptom.icon.ifBlank { "🤧" },
                    fontSize = EmojiSize.Row
                )
            },
            labelProvider = { AppStrings.translateSymptomName(it.nameEt, lang) }
        )

        SummarySection(
            title = AppStrings.get("med.title", lang),
            items = dayData.medications,
            emptyText = dailySummaryNoDoseText(dayData, lang),
            iconProvider = { medication ->
                if (medication.icon.isNotBlank()) {
                    Text(text = medication.icon, fontSize = EmojiSize.Row)
                } else {
                    Icon(
                        imageVector = AppIcons.Medication,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
            },
            labelProvider = { dailySummaryMedicationLabel(it, lang) }
        )

        if (comparedAs != null) {
            Text(text = comparedAs, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Spacer(modifier = Modifier.height(Spacing.sm))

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
private fun SelectedPollenEvidenceRow(
    selectedEvidence: SelectedComparisonEvidence,
    isOverlap: Boolean,
    isExposed: Boolean,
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
    val contribution = buildString {
        val overlapText = AppStrings.get("analysis.effectiveness.evidence.symptom_overlap", lang)
        val exposureText = AppStrings.get("analysis.effectiveness.evidence.exposure_only", lang)

        if (isOverlap) {
            append(overlapText)
        }
        if (isOverlap && isExposed) {
            append(", ")
        }
        if (isExposed) {
            append(exposureText)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            text = AppStrings.get("analysis.effectiveness.selected_pollen", lang),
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
private fun <T> SummarySection(
    title: String,
    items: List<T>,
    emptyText: String,
    iconProvider: @Composable (T) -> Unit,
    labelProvider: (T) -> String
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )

        if (items.isEmpty()) {
            if (emptyText.isNotEmpty()) {
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items.forEach { item ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                    ) {
                        Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                            iconProvider(item)
                        }
                        Text(
                            text = labelProvider(item),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun DailySummaryBottomSheetFullPreview() {
    PollenPreviewTheme {
        val sample = remember {
            DailyEffectiveness(
                date = "2026-08-10",
                dominantPollen = PollenIndicator.BIRCH,
                pollenSeverity = PollenSeverity.HIGH,
                hasSymptoms = true,
                hasMarkedDay = true,
                symptoms = listOf(SymptomRecord(1, "Aevastamine", "🤧")),
                isMedicationDay = true,
                medications = listOf(MedicationRecord(1, "Tsetirisiin (Zyrtec)"))
            )
        }
        Surface(color = MaterialTheme.colorScheme.surface) {
            DailySummaryContent(dayData = sample, lang = AppLanguage.ET)
        }
    }
}
