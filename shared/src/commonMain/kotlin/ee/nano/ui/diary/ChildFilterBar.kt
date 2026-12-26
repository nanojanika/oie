package ee.nano.ui.diary

import ee.nano.ui.common.describedByParent
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.UserProfile
import ee.nano.util.NicknameKind.CHILD
import ee.nano.util.NicknameKind.PERSON
import ee.nano.util.displayNickname
import ee.nano.util.ownDisplayName
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import ee.nano.ui.theme.childColor
import ee.nano.ui.theme.dependentColor
import ee.nano.ui.theme.Spacing
import ee.nano.ui.common.outlinedFilterChipBorder

internal const val PERSON_FILL_ALPHA = 0.20f

@Composable
fun ChildFilterBar(
    linkedChildren: List<LinkedChild>,
    selectedUids: Set<String>,
    dependents: List<DependentPerson>,
    selectedDepIds: Set<String>,
    showOwnData: Boolean,
    profile: UserProfile,
    onSelectPerson: (String?) -> Unit,
    modifier: Modifier = Modifier,
    showOwnChip: Boolean = false
) {
    val lang = LocalAppLanguage.current

    if (linkedChildren.isEmpty() && dependents.isEmpty() && !showOwnChip) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        if (showOwnChip) {
            val ownName = ownDisplayName(profile.nickname, lang)
            val ownLabel = "${profile.avatar} $ownName"
            FilterChip(
                selected = showOwnData,
                border = outlinedFilterChipBorder(selected = showOwnData, selectedFrame = true),
                onClick  = { onSelectPerson(null) },
                label    = { Text(ownLabel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.describedByParent()) },
                modifier = Modifier.semantics {
                    contentDescription = personChipContentDescription(ownLabel, showOwnData, "diary.person_chip.self", lang)
                },
                colors   = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer,
                    containerColor         = MaterialTheme.colorScheme.surfaceVariant,
                    labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }

        linkedChildren.forEach { child ->
            val selected = child.uid in selectedUids
            ChildChip(
                child    = child,
                selected = selected,
                onClick  = { onSelectPerson(child.uid) }
            )
        }

        dependents.forEach { dep ->
            val selected = dep.id in selectedDepIds
            DependentChip(
                dependent = dep,
                selected  = selected,
                onClick   = { onSelectPerson(dep.id) }
            )
        }
    }
}

@Composable
private fun ChildChip(
    child:    LinkedChild,
    selected: Boolean,
    onClick:  () -> Unit
) {
    val lang = LocalAppLanguage.current
    val personColor = MaterialTheme.colorScheme.childColor(child.colorIndex)
    FilterChip(
        selected = selected,
        border = outlinedFilterChipBorder(selected = selected, selectedFrame = true),
        onClick  = onClick,
        modifier = Modifier.semantics {
            contentDescription = personChipContentDescription(
                "${child.avatar} ${displayNickname(child.nickname, CHILD, lang)}",
                selected,
                "diary.person_chip.linked_child",
                lang
            )
        },
        label    = {
            Text(
                "${child.avatar} ${displayNickname(child.nickname, CHILD, lang)}",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.describedByParent()
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = personColor.accent.copy(alpha = PERSON_FILL_ALPHA),
            selectedLabelColor     = personColor.label,
            containerColor         = MaterialTheme.colorScheme.surfaceVariant,
            labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
        )
    )
}

@Composable
private fun DependentChip(
    dependent: DependentPerson,
    selected:  Boolean,
    onClick:   () -> Unit
) {
    val lang = LocalAppLanguage.current
    val personColor = MaterialTheme.colorScheme.dependentColor(dependent.colorIndex)
    FilterChip(
        selected = selected,
        border = outlinedFilterChipBorder(selected = selected, selectedFrame = true),
        onClick  = onClick,
        modifier = Modifier.semantics {
            contentDescription = personChipContentDescription(
                "${dependent.avatar} ${displayNickname(dependent.nickname, PERSON, lang)}",
                selected,
                "diary.person_chip.managed",
                lang
            )
        },
        label    = {
            Text(
                "${dependent.avatar} ${displayNickname(dependent.nickname, PERSON, lang)}",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.describedByParent()
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = personColor.accent.copy(alpha = PERSON_FILL_ALPHA),
            selectedLabelColor     = personColor.label,
            containerColor         = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.40f),
            labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
        )
    )
}

internal fun personChipContentDescription(label: String, selected: Boolean, typeKey: String, lang: AppLanguage): String =
    chipContentDescription("$label, ${AppStrings.get(typeKey, lang)}", selected, lang)

internal fun chipContentDescription(label: String, selected: Boolean, lang: AppLanguage): String =
    "$label, ${AppStrings.get(if (selected) "diary.person_chip.selected" else "diary.person_chip.not_selected", lang)}"
