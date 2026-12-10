package ee.nano.ui.diary

import ee.nano.ui.common.ClearWhenTurnedReadOnly
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.common.ChipWithTrailingAction
import ee.nano.ui.common.TextInputKind
import ee.nano.ui.common.ValueSlider
import ee.nano.ui.common.rememberDoneClearsFocus
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.Spacing
import ee.nano.ui.common.outlinedFilterChipBorder

internal val SYMPTOM_EMOJIS = listOf(
    "🤧", "🤒", "🫳", "😷", "👁", "🔴", "😤", "🤕", "😴", "🧣", "👃", "😢",
    "🔥", "🩸", "🌡️", "💊", "🌿", "🤢", "🤮", "🥵", "🥶", "🫠", "🥴", "😵", "🩹", "🩺"
)

private const val MID_SCALE_SEVERITY = 3

@Composable
fun SymptomPicker(
    allSymptoms:      List<SymptomRecord>,
    selectedSymptoms: Map<Long, Int?>,
    onToggle:         (symptomId: Long, severity: Int?) -> Unit,
    onAddCustom:      (nameEt: String, icon: String) -> Unit,
    onEditCustom:     (SymptomRecord) -> Unit,
    onDeleteCustom:   (SymptomRecord) -> Unit,
    modifier:         Modifier = Modifier,
    enabled:          Boolean = true
) {
    val lang = LocalAppLanguage.current
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var symptomToEditId by rememberSaveable { mutableStateOf<Long?>(null) }
    val symptomToEdit = symptomToEditId?.let { id -> allSymptoms.firstOrNull { it.id == id } }
    var symptomToDeleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    val symptomToDelete = symptomToDeleteId?.let { id -> allSymptoms.firstOrNull { it.id == id } }
    ClearWhenTurnedReadOnly(readOnly = !enabled) {
        showAddDialog = false
        symptomToEditId = null
        symptomToDeleteId = null
    }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    val suggestedSymptomIcon = remember(allSymptoms) {
        val usedIcons = allSymptoms.map { it.icon }.toSet()
        SYMPTOM_EMOJIS.firstOrNull { it !in usedIcons }
            ?: SYMPTOM_EMOJIS[allSymptoms.count { it.isCustom } % SYMPTOM_EMOJIS.size]
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text       = AppStrings.get("symptom.title", lang),
                style      = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            if (enabled) {
                FilterChip(
                    selected = false,
                    border = outlinedFilterChipBorder(selected = false),
                    onClick  = { showAddDialog = true },
                    label    = { Text(AppStrings.get("symptom.add_custom", lang), style = MaterialTheme.typography.labelMedium) },
                    leadingIcon = {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                    }
                )
            }

            allSymptoms.forEach { symptom ->
                val isSelected = symptom.id in selectedSymptoms
                var longPressed by remember(symptom.id) { mutableStateOf(false) }

                val chip: @Composable () -> Unit = {
                    FilterChip(
                        selected = isSelected,
                        border = outlinedFilterChipBorder(selected = isSelected, enabled = enabled),
                        enabled  = enabled,
                        onClick  = {
                            if (longPressed) {
                                longPressed = false
                            } else if (isSelected) {
                                onToggle(symptom.id, null)
                            } else {
                                onToggle(symptom.id, MID_SCALE_SEVERITY)
                            }
                        },
                        label = {
                            Text("${symptom.icon} ${AppStrings.translateSymptomName(symptom.nameEt, lang)}",
                                style = MaterialTheme.typography.labelMedium)
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = if (!enabled || !symptom.isCustom) Modifier else Modifier
                            .pointerInput(symptom) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    longPressed = false
                                    if (awaitLongPressOrCancellation(down.id) != null) {
                                        longPressed = true
                                        symptomToEditId = symptom.id
                                    }
                                }
                            }
                            .semantics {
                                onLongClick(label = AppStrings.get("symptom.edit_dialog", lang)) {
                                    symptomToEditId = symptom.id
                                    true
                                }
                            },
                        trailingIcon = if (symptom.isCustom && enabled) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        } else null
                    )
                }
                if (symptom.isCustom && enabled) {
                    ChipWithTrailingAction(
                        actionLabel   = "${AppStrings.get("symptom.edit_dialog", lang)}: " +
                                        "${symptom.icon} ${AppStrings.translateSymptomName(symptom.nameEt, lang)}",
                        onAction      = { symptomToEditId = symptom.id },
                        onLongAction  = { symptomToEditId = symptom.id },
                        actionTestTag = "symptom-edit-${symptom.id}",
                        chip          = chip
                    )
                } else {
                    chip()
                }
            }
        }

        if (selectedSymptoms.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text  = AppStrings.get("symptom.strength_heading", lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                )
                val infoState = AppStrings.get(if (showInfo) "a11y.expanded" else "a11y.collapsed", lang)
                IconButton(
                    onClick  = { showInfo = !showInfo },
                    modifier = Modifier
                        .testTag("symptom-strength-info")
                        .semantics { stateDescription = infoState }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = AppStrings.get("allergen.level_info_button", lang),
                        tint       = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                        modifier   = Modifier.size(14.dp)
                    )
                }
            }
            androidx.compose.animation.AnimatedVisibility(visible = showInfo) {
                Text(
                    text     = AppStrings.get("allergen.level_info", lang),
                    style    = MaterialTheme.typography.labelSmall,
                    color    = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(vertical = Spacing.xs)
                )
            }
        }

        selectedSymptoms.forEach { (sid, sev) ->
            val symptom = allSymptoms.find { it.id == sid } ?: return@forEach
            Row(
                modifier          = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                Text(
                    text     = "${symptom.icon} ${AppStrings.translateSymptomName(symptom.nameEt, lang)}",
                    style    = MaterialTheme.typography.bodySmall,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
                    modifier = Modifier.weight(0.4f)
                )
                val sliderName = "${symptom.icon} ${AppStrings.translateSymptomName(symptom.nameEt, lang)}"
                val feelingText = sev?.let { "$it/5" } ?: AppStrings.get("symptom.not_rated", lang)
                ValueSlider(
                    value         = (sev ?: MID_SCALE_SEVERITY).toFloat(),
                    onValueChange = { onToggle(sid, it.toInt().coerceIn(1, 5)) },
                    enabled       = enabled,
                    valueRange    = 1f..5f,
                    steps         = 3,
                    modifier      = Modifier.weight(0.6f).semantics {
                        contentDescription = sliderName
                        stateDescription   = feelingText
                    },
                    colors        = SliderDefaults.colors(
                        thumbColor       = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
                Text(
                    text  = feelingText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        }
    }

    if (showAddDialog && enabled) {
        SymptomEditDialog(
            title     = AppStrings.get("symptom.add_dialog", lang),
            initialIcon = suggestedSymptomIcon,
            onConfirm = { name, icon ->
                onAddCustom(name, icon)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false }
        )
    }

    symptomToEdit?.takeIf { enabled }?.let { symptom ->
        key(symptom.id) {
            SymptomEditDialog(
                title          = AppStrings.get("symptom.edit_dialog", lang),
                initialName    = symptom.nameEt,
                initialIcon    = symptom.icon,
                onConfirm      = { name, icon ->
                    onEditCustom(symptom.copy(nameEt = name, icon = icon))
                    symptomToEditId = null
                },
                onDismiss      = { symptomToEditId = null },
                onDelete       = { symptomToDeleteId = symptom.id }
            )
        }
    }

    symptomToDelete?.takeIf { enabled }?.let { symptom ->
        DeleteConfirmDialog(
            title        = AppStrings.get("catalog.delete_sym_title", lang),
            body         = AppStrings.get("catalog.delete_sym_body", lang),
            confirmLabel = AppStrings.get("action.delete", lang),
            cancelLabel  = AppStrings.get("action.cancel", lang),
            onConfirm    = {
                if (symptomToDeleteId == symptom.id) {
                    symptomToDeleteId = null
                    symptomToEditId = null
                    onDeleteCustom(symptom)
                }
            },
            onDismiss    = { symptomToDeleteId = null },
            testTagPrefix = "symptom-delete"
        )
    }
}

@Composable
private fun SymptomEditDialog(
    title:         String,
    initialName:   String = "",
    initialIcon:   String = "🌿",
    onConfirm:     (name: String, icon: String) -> Unit,
    onDismiss:     () -> Unit,
    onDelete:      (() -> Unit)? = null
) {
    val lang = LocalAppLanguage.current
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
    var pickedIcon by rememberSaveable(initialName) { mutableStateOf<String?>(null) }
    val icon = pickedIcon ?: initialIcon

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text  = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                OutlinedTextField(
                    value         = name,
                    onValueChange = { name = it },
                    keyboardOptions = TextInputKind.ITEM_NAME.keyboardOptions,
                    label         = { Text(AppStrings.get("symptom.name_label", lang)) },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )

                Text(
                    text       = AppStrings.get("symptom.choose_emoji", lang),
                    style      = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                )

                FlowRow(modifier = Modifier.selectableGroup()) {
                    SYMPTOM_EMOJIS.forEach { emoji ->
                        EmojiButton(
                            emoji    = emoji,
                            selected = emoji == icon,
                            onClick  = { pickedIcon = emoji }
                        )
                    }
                }

                OutlinedTextField(
                    value         = icon,
                    onValueChange = { pickedIcon = it },
                    keyboardOptions = TextInputKind.EMOJI.keyboardOptions,
                    keyboardActions = rememberDoneClearsFocus(),
                    label         = { Text(AppStrings.get("symptom.icon_label", lang)) },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )

                if (onDelete != null) {
                    Spacer(Modifier.height(Spacing.sm))
                    TextButton(
                        onClick = onDelete,
                        colors  = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(AppStrings.get("symptom.delete", lang))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onConfirm(name.trim(), icon.trim().ifEmpty { initialIcon })
                    }
                },
                enabled = name.isNotBlank(),
                shape = MaterialTheme.shapes.small
            ) { Text(AppStrings.get("symptom.save", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = MaterialTheme.shapes.small) { Text(AppStrings.get("symptom.cancel", lang)) }
        }
    )
}

@Composable
private fun EmojiButton(
    emoji:    String,
    selected: Boolean,
    onClick:  () -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer
             else MaterialTheme.colorScheme.surfaceVariant

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(40.dp)
            .testTag("symptom-emoji-$emoji")
            .clip(CircleShape)
            .background(bg)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text      = emoji,
            fontSize  = EmojiSize.Control,
            textAlign = TextAlign.Center
        )
    }
}
