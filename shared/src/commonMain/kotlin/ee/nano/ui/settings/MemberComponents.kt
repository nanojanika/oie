package ee.nano.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.NicknameKind
import ee.nano.util.displayNickname
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.Spacing

@Composable
fun LinkedParentRow(
    parent: LinkedParent,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    Row(
        modifier              = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.xs),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Text(parent.avatar, fontSize = EmojiSize.Avatar)
            Column {
                Text(
                    text  = displayNickname(parent.nickname, NicknameKind.PARENT, lang),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text  = AppStrings.get("settings.linked_parent_label", lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f)
                )
            }
        }
    }
}

@Composable
fun LinkedChildRow(
    child:    LinkedChild,
    modifier: Modifier = Modifier,
    unlinkEnabled: Boolean = true,
    onUnlink: () -> Unit
) {
    val lang = LocalAppLanguage.current
    Row(
        modifier              = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.xs),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment    = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Text(child.avatar, fontSize = EmojiSize.Avatar)
            Column {
                Text(
                    text  = displayNickname(child.nickname, NicknameKind.CHILD, lang),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (child.isInactive) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface
                )
                if (child.isInactive) {
                    Text(
                        text = AppStrings.get("settings.account.inactive_status", lang),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
        IconButton(onClick = onUnlink, enabled = unlinkEnabled) {
            Icon(
                Icons.Default.Delete,
                contentDescription = AppStrings.get("settings.remove", lang),
                tint = if (unlinkEnabled) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            )
        }
    }
}

@Composable
fun DependentPersonRow(
    person: DependentPerson,
    onEdit:     () -> Unit,
    onDelete:  () -> Unit,
    modifier:  Modifier = Modifier,
    deleteEnabled: Boolean = true,
    editEnabled: Boolean = true
) {
    val lang = LocalAppLanguage.current
    Row(
        modifier              = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.xs),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Text(person.avatar, fontSize = EmojiSize.Avatar)
            Column {
                Text(
                    text  = displayNickname(person.nickname, NicknameKind.PERSON, lang),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text  = AppStrings.get("settings.managed_person_label", lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f)
                )
            }
        }
        Row {
            IconButton(onClick = onEdit, enabled = editEnabled) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = AppStrings.get("action.edit", lang),
                    tint = if (editEnabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                )
            }
            IconButton(onClick = onDelete, enabled = deleteEnabled) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = AppStrings.get("settings.remove", lang),
                    tint = if (deleteEnabled) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                )
            }
        }
    }
}
