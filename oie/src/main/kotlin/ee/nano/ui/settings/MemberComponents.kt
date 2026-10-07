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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.NicknameKind
import ee.nano.util.displayNickname

@Composable
fun LinkedParentRow(
    parent: LinkedParent
) {
    val lang = LocalAppLanguage.current
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(parent.avatar, fontSize = 28.sp)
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
    onUnlink: () -> Unit
) {
    val lang = LocalAppLanguage.current
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment    = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(child.avatar, fontSize = 28.sp)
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
        IconButton(onClick = onUnlink) {
            Icon(
                Icons.Default.Delete,
                contentDescription = AppStrings.get("settings.remove", lang),
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
fun DependentPersonRow(
    person: DependentPerson,
    onEdit:     () -> Unit,
    onDelete:  () -> Unit,
    deleteEnabled: Boolean = true
) {
    val lang = LocalAppLanguage.current
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(person.avatar, fontSize = 28.sp)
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
            IconButton(onClick = onEdit) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = AppStrings.get("action.edit", lang),
                    tint = MaterialTheme.colorScheme.primary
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
