package ee.nano.ui.settings

import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import ee.nano.ui.common.RowOpensIcon
import ee.nano.ui.common.opensOnTap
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
import ee.nano.util.NicknameKind.CHILD
import ee.nano.util.NicknameKind.PARENT
import ee.nano.util.NicknameKind.PERSON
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
                    text  = displayNickname(parent.nickname, PARENT, lang),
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
                    text  = displayNickname(child.nickname, CHILD, lang),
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
    modifier:  Modifier = Modifier,
    deleteEnabled: Boolean = true
) {
    val lang = LocalAppLanguage.current
    Row(
        modifier              = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .opensOnTap(AppStrings.get("action.edit", lang), onOpen = onEdit)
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
                    text  = displayNickname(person.nickname, PERSON, lang),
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
            RowOpensIcon(Icons.Default.Edit, MaterialTheme.colorScheme.primary, 24.dp)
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
