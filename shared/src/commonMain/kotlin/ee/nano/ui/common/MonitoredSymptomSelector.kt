package ee.nano.ui.common

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.SymptomRecord
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@Composable
fun MonitoredSymptomSelector(
    monitoredSymptomIds: Set<Long>,
    allSymptoms: List<SymptomRecord>,
    onToggleSymptom: (Long) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (allSymptoms.isEmpty()) return

    val lang = LocalAppLanguage.current
    val colors = MaterialTheme.colorScheme
    val hasSymptoms = monitoredSymptomIds.any { it > 0 }
    ChoiceMenuChip(
        label = when {
            monitoredSymptomIds.isEmpty() -> AppStrings.get("pollen.all_symptoms", lang)
            monitoredSymptomIds.size == 1 && monitoredSymptomIds.contains(MARKED_DAY_SYMPTOM_ID) -> AppStrings.get("pollen.marked_day_default", lang)
            monitoredSymptomIds.size == 1 -> {
                val id = monitoredSymptomIds.first()
                allSymptoms.find { it.id == id }?.let { AppStrings.translateSymptomName(it.nameEt, lang) } ?: ""
            }
            else -> AppStrings.getPlural("pollen.symptoms_selected_count", monitoredSymptomIds.size, lang).replace("{count}", monitoredSymptomIds.size.toString())
        },
        containerColor = if (hasSymptoms) colors.tertiaryContainer else colors.secondaryContainer,
        labelColor = if (hasSymptoms) colors.onTertiaryContainer else colors.onSecondaryContainer,
        everythingShown = monitoredSymptomIds.isEmpty(),
        onShowEverything = onClearAll,
        modifier = modifier,
        chipIcon = { DynamicSymptomMarkIcon(symptoms = monitoredSymptomIds, allSymptoms = allSymptoms) },
        everythingIcon = { SymptomMarkAll() }
    ) {
        ChoiceMenuItem(checked = MARKED_DAY_SYMPTOM_ID in monitoredSymptomIds, onToggle = { onToggleSymptom(MARKED_DAY_SYMPTOM_ID) }) {
            MarkedDayMark()
            Text(AppStrings.get("pollen.marked_day_default", lang), style = MaterialTheme.typography.labelSmall)
        }
        HorizontalDivider()

        allSymptoms.forEach { symptom ->
            ChoiceMenuItem(checked = symptom.id in monitoredSymptomIds, onToggle = { onToggleSymptom(symptom.id) }) {
                Text(symptom.icon, style = MaterialTheme.typography.labelSmall)
                Text(AppStrings.translateSymptomName(symptom.nameEt, lang), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
