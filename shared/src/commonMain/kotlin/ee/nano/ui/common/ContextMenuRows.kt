package ee.nano.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.UserProfile
import ee.nano.ui.diary.PERSON_FILL_ALPHA
import ee.nano.ui.diary.chipContentDescription
import ee.nano.ui.diary.personChipContentDescription
import ee.nano.ui.theme.PersonColor
import ee.nano.ui.theme.Spacing
import ee.nano.ui.theme.childColor
import ee.nano.ui.theme.dependentColor
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.NicknameKind.CHILD
import ee.nano.util.NicknameKind.PERSON
import ee.nano.util.displayNickname
import ee.nano.util.ownDisplayName

private val AVATAR_PADDING = 12.dp

internal data class MenuPerson(
    val id: String?,
    val avatar: String,
    val name: String,
    val typeKey: String,
    val selected: Boolean,
    val color: PersonColor,
    val fill: Color
)

@Composable
internal fun menuPersons(
    active: PersonTarget,
    profile: UserProfile,
    linkedChildren: List<LinkedChild>,
    dependents: List<DependentPerson>,
    lang: AppLanguage
): List<MenuPerson> {
    val colors = MaterialTheme.colorScheme
    val own = MenuPerson(
        id = null,
        avatar = profile.avatar,
        name = ownDisplayName(profile.nickname, lang),
        typeKey = "diary.person_chip.self",
        selected = active == PersonTarget.Self,
        color = PersonColor(accent = colors.primary, label = colors.onPrimaryContainer),
        fill = colors.primaryContainer
    ).takeIf { shouldShowOwnPersonChip(profile) }
    val children = linkedChildren.map { child ->
        val color = colors.childColor(child.colorIndex)
        MenuPerson(
            id = child.uid,
            avatar = child.avatar,
            name = displayNickname(child.nickname, CHILD, lang),
            typeKey = "diary.person_chip.linked_child",
            selected = active == PersonTarget.LinkedChild(child.uid),
            color = color,
            fill = color.accent.copy(alpha = PERSON_FILL_ALPHA)
        )
    }
    val managed = dependents.map { dependent ->
        val color = colors.dependentColor(dependent.colorIndex)
        MenuPerson(
            id = dependent.id,
            avatar = dependent.avatar,
            name = displayNickname(dependent.nickname, PERSON, lang),
            typeKey = "diary.person_chip.managed",
            selected = active == PersonTarget.ManagedDependent(dependent.id),
            color = color,
            fill = color.accent.copy(alpha = PERSON_FILL_ALPHA)
        )
    }
    return listOfNotNull(own) + children + managed
}

@Composable
internal fun PersonRow(person: MenuPerson, onChoose: () -> Unit, modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    MenuRow(
        spoken = personChipContentDescription("${person.avatar} ${person.name}", person.selected, person.typeKey, lang),
        selected = person.selected,
        fill = person.fill,
        labelColor = person.color.label,
        frame = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
        avatar = { PersonAvatar(person) },
        onChoose = onChoose,
        modifier = modifier
    ) {
        Text(person.name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.describedByParent())
        Text(AppStrings.get(person.typeKey, lang), style = MaterialTheme.typography.labelSmall, modifier = Modifier.describedByParent())
    }
}

@Composable
private fun PersonAvatar(person: MenuPerson) {
    val avatarStyle = MaterialTheme.typography.labelLarge
    val side = with(LocalDensity.current) { avatarStyle.lineHeight.toDp() } + AVATAR_PADDING
    Box(
        modifier = Modifier
            .size(side)
            .clip(CircleShape)
            .background(person.fill)
            .border(2.dp, person.color.accent, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(person.avatar, style = avatarStyle, modifier = Modifier.describedByParent())
    }
}

@Composable
internal fun StationRow(name: String, selected: Boolean, onChoose: () -> Unit, modifier: Modifier = Modifier) {
    MenuRow(
        spoken = chipContentDescription(name, selected, LocalAppLanguage.current),
        selected = selected,
        fill = MaterialTheme.colorScheme.primaryContainer,
        labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        onChoose = onChoose,
        modifier = modifier
    ) {
        Text(name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.describedByParent())
    }
}

@Composable
private fun MenuRow(
    spoken: String,
    selected: Boolean,
    fill: Color,
    labelColor: Color,
    onChoose: () -> Unit,
    modifier: Modifier = Modifier,
    frame: BorderStroke? = null,
    avatar: (@Composable () -> Unit)? = null,
    label: @Composable ColumnScope.() -> Unit
) {
    val shape = MaterialTheme.shapes.small
    val mark = if (selected) Modifier.background(fill, shape).then(if (frame != null) Modifier.border(frame, shape) else Modifier) else Modifier
    val contentColor = if (selected) labelColor else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Column(content = label) },
        onClick = onChoose,
        leadingIcon = avatar,
        trailingIcon = if (selected) {
            { Icon(Icons.Default.Check, contentDescription = null) }
        } else {
            null
        },
        colors = MenuDefaults.itemColors(textColor = contentColor, trailingIconColor = contentColor),
        modifier = modifier
            .padding(horizontal = Spacing.xs)
            .clip(shape)
            .then(mark)
            .semantics { contentDescription = spoken }
    )
}
