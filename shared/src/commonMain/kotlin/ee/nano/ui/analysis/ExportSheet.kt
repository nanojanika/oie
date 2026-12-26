package ee.nano.ui.analysis

import ee.nano.ui.common.describedByParent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.*
import ee.nano.domain.usecase.selfExportName
import ee.nano.ui.theme.AppIcons
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.common.MIN_TOUCH_TARGET
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.theme.sheetContainer
import ee.nano.util.NicknameKind
import ee.nano.util.displayNickname
import ee.nano.ui.theme.Spacing

const val EXPORT_SELF_KEY = "self"

data class ExportPersonOption(
    val key: String,
    val displayName: String,
    val isActive: Boolean,
    val hasAllergens: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSetupSheet(
    uiState: AnalysisDataUiState,
    people: List<ExportPersonOption>,
    selectedKeys: Set<String>,
    selectedNames: List<String>,
    fileName: String,
    exportReady: Boolean = true,
    onTogglePerson: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val compactHeight = rememberIsCompactHeight()
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    val period = "${DateUtils.isoToDisplay(uiState.startDate)} - ${DateUtils.isoToDisplay(uiState.endDate)}"
    val peopleLabel = selectedNames.filter { it.isNotBlank() }.joinToString(", ").ifBlank { AppStrings.get("pollen.mine", lang) }
    val groups = listOf(
        AppStrings.get("analysis.export_group_pollen", lang),
        AppStrings.get(exportHealthGroupKey(selectedKeys, people), lang),
        AppStrings.get("analysis.export_group_med_periods", lang),
        AppStrings.get("analysis.export_group_med_taken", lang)
    ).joinToString(", ")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.sheetContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = Spacing.lg, end = Spacing.lg, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = AppStrings.get("analysis.export_setup_title", lang),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                )
            ) {
                Text(
                    text = AppStrings.get("analysis.export_privacy", lang),
                    modifier = Modifier.padding(Spacing.md),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = AppStrings.get("analysis.export_preview_cd", lang)
                    },
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                ExportPreviewRow(AppStrings.get("context.person", lang), peopleLabel)
                ExportPreviewRow(AppStrings.get("context.period", lang), period)
                ExportPreviewRow(
                    AppStrings.get("analysis.export_pollen_station", lang),
                    uiState.selectedStation.name(lang)
                )
                ExportPreviewRow(
                    AppStrings.get("context.place", lang),
                    AppStrings.get("analysis.export_place_note", lang)
                )
                ExportPreviewRow(AppStrings.get("analysis.export_groups", lang), groups)
                ExportPreviewRow(AppStrings.get("analysis.export_filename", lang), fileName)
            }
            if (people.size > 1) {
                TextButton(onClick = { showAdvanced = !showAdvanced }, shape = MaterialTheme.shapes.small) {
                    Text(
                        if (showAdvanced) {
                            AppStrings.get("analysis.export_hide_advanced", lang)
                        } else {
                            AppStrings.get("analysis.export_show_advanced", lang)
                        }
                    )
                }
                AnimatedVisibility(visible = showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        people.forEach { person ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MIN_TOUCH_TARGET)
                                    .toggleable(
                                        value = person.key in selectedKeys,
                                        role = Role.Checkbox,
                                        onValueChange = { onTogglePerson(person.key) }
                                    )
                                    .testTag("export-person-${person.key}")
                                    .padding(start = Spacing.md),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                            ) {
                                Checkbox(checked = person.key in selectedKeys, onCheckedChange = null)
                                Text(
                                    text = if (person.isActive) {
                                        "${person.displayName} (${AppStrings.get("analysis.export_active_person", lang)})"
                                    } else {
                                        person.displayName
                                    },
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            }
            if (!exportReady) {
                Text(
                    text = AppStrings.get("analysis.export_still_syncing", lang),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            if (compactHeight) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ExportSaveButton(onSave, Modifier.weight(1f), enabled = exportReady)
                    ExportShareButton(onShare, Modifier.weight(1f), enabled = exportReady)
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ExportSaveButton(onSave, Modifier.fillMaxWidth(), enabled = exportReady)
                    ExportShareButton(onShare, Modifier.fillMaxWidth(), enabled = exportReady)
                }
            }
        }
    }
}

@Composable
fun ExportPreviewRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(112.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun ExportSaveButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val lang = LocalAppLanguage.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.semantics {
            contentDescription = AppStrings.get("analysis.export_save_cd", lang)
        },
        shape = MaterialTheme.shapes.small
    ) {
        Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(Spacing.sm))
        Text(AppStrings.get("analysis.export_save", lang), modifier = Modifier.describedByParent())
    }
}

@Composable
fun ExportShareButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val lang = LocalAppLanguage.current
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.semantics {
            contentDescription = AppStrings.get("analysis.export_share_cd", lang)
        },
        shape = MaterialTheme.shapes.small
    ) {
        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(Spacing.sm))
        Text(AppStrings.get("analysis.export_share", lang), modifier = Modifier.describedByParent())
    }
}

fun exportKeysToUse(selectedKeys: Set<String>, people: List<ExportPersonOption>, activeKey: String): Set<String> {
    val offered = people.map { it.key }.toSet()
    return selectedKeys.filterTo(LinkedHashSet()) { it in offered }.ifEmpty { linkedSetOf(activeKey) }
}

internal fun exportHealthGroupKey(selectedKeys: Set<String>, people: List<ExportPersonOption>): String {
    val activeKey = people.firstOrNull { it.isActive }?.key ?: EXPORT_SELF_KEY
    val exportKeys = exportKeysToUse(selectedKeys, people, activeKey)
    return if (people.any { it.hasAllergens && it.key in exportKeys }) "analysis.export_group_health" else "analysis.export_group_symptoms"
}

fun exportPersonOptions(
    activePerson: PersonTarget,
    profile: UserProfile?,
    linkedChildren: List<LinkedChild>,
    dependents: List<DependentPerson>,
    lang: AppLanguage
): List<ExportPersonOption> {
    val selfName = selfExportName(profile ?: UserProfile(), lang)
    val options = mutableListOf(
        ExportPersonOption(EXPORT_SELF_KEY, selfName, activePerson == PersonTarget.Self)
    )
    linkedChildren.forEach { child ->
        val key = "child:${child.uid}"
        options += ExportPersonOption(
            key = key,
            displayName = "${child.avatar} ${displayNickname(child.nickname, NicknameKind.CHILD, lang)}",
            isActive = activePerson == PersonTarget.LinkedChild(child.uid)
        )
    }
    dependents.forEach { dependent ->
        val key = "dependent:${dependent.id}"
        options += ExportPersonOption(
            key = key,
            displayName = "${dependent.avatar} ${displayNickname(dependent.nickname, NicknameKind.PERSON, lang)}",
            isActive = activePerson == PersonTarget.ManagedDependent(dependent.id)
        )
    }
    return options.sortedByDescending { it.isActive }
}
