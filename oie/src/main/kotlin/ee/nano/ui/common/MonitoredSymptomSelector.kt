package ee.nano.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.SymptomRecord
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@OptIn(ExperimentalMaterial3Api::class)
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
    var symptomMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = modifier.padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = AppStrings.get("oie.symptoms", lang),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
        
        Box {
            FilterChip(
                selected = true,
                onClick = { symptomMenuExpanded = true },
                label = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DynamicSymptomMarkIcon(symptoms = monitoredSymptomIds, allSymptoms = allSymptoms)
                        Text(
                            text = when {
                                monitoredSymptomIds.isEmpty() -> AppStrings.get("oie.all_symptoms", lang)
                                monitoredSymptomIds.size == 1 && monitoredSymptomIds.contains(-1L) -> AppStrings.get("oie.wellbeing_default", lang)
                                monitoredSymptomIds.size == 1 -> {
                                    val id = monitoredSymptomIds.first()
                                    allSymptoms.find { it.id == id }?.let { AppStrings.translateSymptomName(it.nameEt, lang) } ?: ""
                                }
                                else -> "${monitoredSymptomIds.size} ${if (lang == ee.nano.util.AppLanguage.EN) "selected" else "valitud"}"
                            },
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = if (monitoredSymptomIds.any { it > 0 })
                        MaterialTheme.colorScheme.tertiaryContainer
                    else
                        MaterialTheme.colorScheme.secondaryContainer,
                    selectedLabelColor = if (monitoredSymptomIds.any { it > 0 })
                        MaterialTheme.colorScheme.onTertiaryContainer
                    else
                        MaterialTheme.colorScheme.onSecondaryContainer
                )
            )
            DropdownMenu(
                expanded = symptomMenuExpanded,
                onDismissRequest = { symptomMenuExpanded = false }
            ) {
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            androidx.compose.material3.Checkbox(checked = monitoredSymptomIds.isEmpty(), onCheckedChange = null)
                            SymptomMarkAll()
                            Text(AppStrings.get("oie.all_symptoms", lang), style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    onClick = {
                        onClearAll()
                        symptomMenuExpanded = false
                    }
                )
                HorizontalDivider()

                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            androidx.compose.material3.Checkbox(checked = -1L in monitoredSymptomIds, onCheckedChange = null)
                            SymptomMarkX()
                            Text(AppStrings.get("oie.wellbeing_default", lang), style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    onClick = {
                        onToggleSymptom(-1L)
                    }
                )
                HorizontalDivider()

                allSymptoms.forEach { symptom ->
                    val isSelected = symptom.id in monitoredSymptomIds
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                androidx.compose.material3.Checkbox(checked = isSelected, onCheckedChange = null)
                                Text(symptom.icon, style = MaterialTheme.typography.labelSmall)
                                Text(AppStrings.translateSymptomName(symptom.nameEt, lang), style = MaterialTheme.typography.labelSmall)
                            }
                        },
                        onClick = {
                            onToggleSymptom(symptom.id)
                        }
                    )
                }
            }
        }
    }
}
