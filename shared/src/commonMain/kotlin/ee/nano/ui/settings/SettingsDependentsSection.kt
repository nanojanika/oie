package ee.nano.ui.settings

import ee.nano.domain.model.Nickname
import ee.nano.domain.model.AVATAR_OPTIONS
import ee.nano.domain.model.DependentPerson
import ee.nano.ui.common.TextInputKind
import ee.nano.ui.common.rememberDoneClearsFocus
import ee.nano.ui.diary.SectionLabel
import ee.nano.ui.theme.AppIcons
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ee.nano.util.NicknameKind.PERSON
import ee.nano.util.displayNickname
import ee.nano.util.isMissingNickname
import ee.nano.ui.theme.Spacing

@Stable
internal class DependentDialogState(
    showAddDependentDialog: MutableState<Boolean>,
    depNicknameInput: MutableState<String>,
    depAvatarInput: MutableState<String>,
    editingDependentId: MutableState<String?>,
    dependentToDeleteId: MutableState<String?>
) {
    var showAddDependentDialog by showAddDependentDialog
    var depNicknameInput by depNicknameInput
    var depAvatarInput by depAvatarInput

    var editingDependentId by editingDependentId
    var dependentToDeleteId by dependentToDeleteId
}

@Composable
internal fun rememberDependentDialogState(): DependentDialogState {
    val showAddDependentDialog = rememberSaveable { mutableStateOf(false) }
    val depNicknameInput = rememberSaveable { mutableStateOf("") }
    val depAvatarInput = rememberSaveable { mutableStateOf(AVATAR_OPTIONS.first()) }
    val editingDependentId = rememberSaveable { mutableStateOf<String?>(null) }
    val dependentToDeleteId = rememberSaveable { mutableStateOf<String?>(null) }
    return remember {
        DependentDialogState(showAddDependentDialog, depNicknameInput, depAvatarInput, editingDependentId, dependentToDeleteId)
    }
}

@Composable
internal fun SettingsDependentDialogs(
    state: DependentDialogState,
    dependents: List<DependentPerson>,
    deletingDependentIds: Set<String>,
    lang: AppLanguage,
    onCreateDependent: (String, String) -> Unit,
    onUpdateDependent: (String, String, String) -> Unit,
    onDeleteDependent: (String) -> Unit
) {
    val dependentToDelete = state.dependentToDeleteId?.let { id -> dependents.find { it.id == id } }
    dependentToDelete?.let { dep ->
        DeleteDependentDialog(
            dep,
            deletingDependentIds,
            lang,
            isPending = { state.dependentToDeleteId == dep.id },
            onClose = { state.dependentToDeleteId = null },
            onDeleteDependent
        )
    }
    if (state.showAddDependentDialog) AddDependentDialog(state, lang, onCreateDependent)
    val editingDependent = state.editingDependentId?.let { id -> dependents.find { it.id == id } }
    editingDependent?.let { dependent ->
        key(dependent.id) { EditDependentDialog(state, dependent, lang, onUpdateDependent) }
    }
}

@Composable
internal fun SettingsDependentsSection(
    state: DependentDialogState,
    dependents: List<DependentPerson>,
    deletingDependentIds: Set<String>,
    isFirebase: Boolean,
    lang: AppLanguage
) {
    DependentsList(state, dependents, deletingDependentIds, isFirebase, lang, onDelete = { state.dependentToDeleteId = it })
}

@Composable
private fun DeleteDependentDialog(
    dep: DependentPerson,
    deletingDependentIds: Set<String>,
    lang: AppLanguage,
    isPending: () -> Boolean,
    onClose: () -> Unit,
    onDeleteDependent: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = { onClose() },
        title = { Text(AppStrings.get("settings.delete_managed_title", lang)) },
        text = {
            Text(
                AppStrings.get("settings.delete_managed_body", lang)
                    .replace("{name}", "${dep.avatar} ${displayNickname(dep.nickname, PERSON, lang)}")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isPending() && dep.id !in deletingDependentIds) {
                        onClose()
                        onDeleteDependent(dep.id)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                shape = MaterialTheme.shapes.small
            ) { Text(AppStrings.get("action.delete", lang)) }
        },
        dismissButton = {
            TextButton(onClick = { onClose() }, shape = MaterialTheme.shapes.small) {
                Text(AppStrings.get("action.cancel", lang))
            }
        }
    )
}

@Composable
private fun AddDependentDialog(state: DependentDialogState, lang: AppLanguage, onCreateDependent: (String, String) -> Unit) {
    AlertDialog(
        onDismissRequest = {
            state.showAddDependentDialog = false
            state.depNicknameInput = ""
            state.depAvatarInput = AVATAR_OPTIONS.first()
        },
        title = { Text(AppStrings.get("settings.add_managed_title", lang)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = state.depNicknameInput,
                    onValueChange = { state.depNicknameInput = Nickname.limit(it) },
                    keyboardOptions = TextInputKind.PERSON_NAME.keyboardOptions,
                    keyboardActions = rememberDoneClearsFocus(),
                    label = { Text(AppStrings.get("settings.name_label", lang)) },
                    placeholder = { Text(AppStrings.get("settings.name_placeholder", lang)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = AppStrings.get("settings.choose_avatar", lang),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
                DependentAvatarPicker(selected = state.depAvatarInput, onSelect = { state.depAvatarInput = it })
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreateDependent(state.depNicknameInput.trim(), state.depAvatarInput)
                    state.showAddDependentDialog = false
                    state.depNicknameInput = ""
                    state.depAvatarInput = AVATAR_OPTIONS.first()
                },
                enabled = state.depNicknameInput.isNotBlank(),
                shape = MaterialTheme.shapes.small
            ) { Text(AppStrings.get("action.add", lang)) }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    state.showAddDependentDialog = false
                    state.depNicknameInput = ""
                    state.depAvatarInput = AVATAR_OPTIONS.first()
                },
                shape = MaterialTheme.shapes.small
            ) { Text(AppStrings.get("action.cancel", lang)) }
        }
    )
}

@Composable
private fun EditDependentDialog(
    state: DependentDialogState,
    dependent: DependentPerson,
    lang: AppLanguage,
    onUpdateDependent: (String, String, String) -> Unit
) {
    var editNicknameInput by rememberSaveable { mutableStateOf(if (isMissingNickname(dependent.nickname, PERSON)) "" else dependent.nickname) }
    var editAvatarInput by rememberSaveable { mutableStateOf(dependent.avatar) }
    AlertDialog(
        onDismissRequest = { state.editingDependentId = null },
        title = { Text(AppStrings.get("settings.edit_managed_title", lang)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = editNicknameInput,
                    onValueChange = { editNicknameInput = Nickname.limit(it) },
                    keyboardOptions = TextInputKind.PERSON_NAME.keyboardOptions,
                    keyboardActions = rememberDoneClearsFocus(),
                    label = { Text(AppStrings.get("settings.name_label", lang)) },
                    placeholder = { Text(AppStrings.get("settings.name_placeholder", lang)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = AppStrings.get("settings.choose_avatar", lang),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
                DependentAvatarPicker(selected = editAvatarInput, onSelect = { editAvatarInput = it })
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onUpdateDependent(dependent.id, editNicknameInput.trim(), editAvatarInput)
                    state.editingDependentId = null
                },
                enabled = editNicknameInput.isNotBlank(),
                shape = MaterialTheme.shapes.small
            ) { Text(AppStrings.get("action.save", lang)) }
        },
        dismissButton = {
            TextButton(onClick = { state.editingDependentId = null }, shape = MaterialTheme.shapes.small) {
                Text(AppStrings.get("action.cancel", lang))
            }
        }
    )
}

@Composable
private fun DependentsList(
    state: DependentDialogState,
    dependents: List<DependentPerson>,
    deletingDependentIds: Set<String>,
    isFirebase: Boolean,
    lang: AppLanguage,
    onDelete: (String) -> Unit
) {
    HorizontalDivider()
    SectionLabel(AppStrings.get("settings.managed_persons", lang))

    Text(
        text = AppStrings.get("settings.managed_persons_desc", lang),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f),
        modifier = Modifier.padding(bottom = Spacing.xs)
    )

    OutlinedButton(
        onClick = { state.showAddDependentDialog = true },
        modifier = Modifier.fillMaxWidth(),
        enabled = isFirebase,
        shape = MaterialTheme.shapes.small
    ) {
        Icon(AppIcons.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(AppStrings.get("settings.add_person", lang))
    }

    if (dependents.isEmpty()) {
        Text(
            text = AppStrings.get("settings.no_managed", lang),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f),
            modifier = Modifier.padding(vertical = Spacing.xs)
        )
    } else {
        dependents.forEach { dep ->
            DependentPersonRow(
                person = dep,
                onEdit = { state.editingDependentId = dep.id },
                onDelete = { onDelete(dep.id) },
                deleteEnabled = dep.id !in deletingDependentIds
            )
        }
    }
}
