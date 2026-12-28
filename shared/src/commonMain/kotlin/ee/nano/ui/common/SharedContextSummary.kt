package ee.nano.ui.common

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.ui.theme.AppIcons
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.NicknameKind.CHILD
import ee.nano.util.NicknameKind.PERSON
import ee.nano.util.displayNickname

@Composable
fun CompactSharedContextSummary(
    selectedContext: SelectedAppContext,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    modifier: Modifier = Modifier,
    profile: UserProfile? = null,
    linkedChildren: List<LinkedChild> = emptyList(),
    dependents: List<DependentPerson> = emptyList(),
    showPlace: Boolean,
    showPerson: Boolean = true,
    showPeriod: Boolean = true,
    shownPeriod: ShownPeriod? = null
) {
    val lang = LocalAppLanguage.current
    val labels = contextSummaryLabels(
        selectedContext = shownPeriod?.range?.takeIf { it.isComplete }
            ?.let { selectedContext.copy(dateRange = it) } ?: selectedContext,
        person = personLabel(selectedContext.activePerson, profile, linkedChildren, dependents, lang),
        shown = ShownChips(person = showPerson, period = showPeriod, place = showPlace),
        lang = lang
    )
    val state = AppStrings.get(if (expanded) "a11y.expanded" else "a11y.collapsed", lang)
    val actionLabel = AppStrings.get(if (expanded) "context.close_options" else "context.open_options", lang)

    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .clearAndSetSemantics {
                contentDescription = labels.announcement
                stateDescription = state
                role = Role.Button
                onClick(label = actionLabel) {
                    onToggleExpanded()
                    true
                }
            },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showPerson) ContextChip(labels.personValue, expanded, onToggleExpanded)
        if (showPeriod) ContextChip(labels.periodValue, expanded, onToggleExpanded)
        if (showPlace) ContextChip(labels.placeValue, expanded, onToggleExpanded)
    }
}

@Composable
internal fun ContextChip(
    text: String,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    modifier: Modifier = Modifier,
    textModifier: Modifier = Modifier
) {
    AssistChip(
        onClick = onToggleExpanded,
        modifier = modifier,
        border = outlinedAssistChipBorder(),
        label = { CompactChipText(text, textModifier) },
        trailingIcon = {
            Icon(
                imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(AssistChipDefaults.IconSize),
                tint = MaterialTheme.colorScheme.primary
            )
        }
    )
}

@Composable
internal fun ContextValueChip(text: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = AssistChipDefaults.shape, border = outlinedAssistChipBorder()) {
        Box(modifier = Modifier.heightIn(min = AssistChipDefaults.Height).padding(horizontal = Spacing.lg), contentAlignment = Alignment.Center) {
            CompactChipText(text, Modifier.describedByParent())
        }
    }
}

@Composable
private fun CompactChipText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

private data class ContextSummaryLabels(
    val personValue: String,
    val periodValue: String,
    val placeValue: String,
    val announcement: String
)

private data class ShownChips(val person: Boolean, val period: Boolean, val place: Boolean)

private fun contextSummaryLabels(
    selectedContext: SelectedAppContext,
    person: String,
    shown: ShownChips,
    lang: AppLanguage
): ContextSummaryLabels {
    val selectedPeriod = if (!selectedContext.useCustomRange) {
        selectedContext.dateRangePreset.label(lang)
    } else {
        selectedContext.dateRange.takeIf { it.isComplete }
            ?.let { "${isoToShortDisplay(it.startIso.orEmpty())}-${isoToShortDisplay(it.endIso.orEmpty())}" }
    }
    val period = selectedPeriod ?: AppStrings.get("context.no_period", lang)
    val place = selectedContext.station.name(lang)

    val parts = buildList {
        if (shown.person) add("${AppStrings.get("context.person", lang)} $person")
        if (shown.period) add("${AppStrings.get("context.period", lang)} $period")
        if (shown.place) add("${AppStrings.get("context.place", lang)} $place")
    }
    val announcement = "${AppStrings.get("context.summary_cd", lang)}: ${parts.joinToString(", ")}"

    return ContextSummaryLabels(
        personValue = person,
        periodValue = compactPeriodLabel(selectedPeriod, lang),
        placeValue = place,
        announcement = announcement
    )
}

internal fun compactPeriodLabel(selectedPeriod: String?, lang: AppLanguage): String =
    selectedPeriod
        ?: "${AppStrings.get("context.period", lang)}: ${AppStrings.get("context.no_period", lang)}"

internal fun personLabel(
    target: PersonTarget,
    profile: UserProfile?,
    linkedChildren: List<LinkedChild>,
    dependents: List<DependentPerson>,
    lang: AppLanguage
): String = when (target) {
    PersonTarget.Self -> {
        if (profile?.nickname?.isBlank() == true) {
            "👤 ${AppStrings.get("context.person.guest", lang)}"
        } else {
            "${profile?.avatar ?: "👤"} ${profile?.nickname?.ifBlank { null } ?: AppStrings.get("pollen.mine", lang)}"
        }
    }
    is PersonTarget.LinkedChild ->
        linkedChildren
            .firstOrNull { it.uid == target.uid }
            ?.let { "${it.avatar} ${displayNickname(it.nickname, CHILD, lang)}" }
            ?: "👤 ${displayNickname(null, CHILD, lang)}"
    is PersonTarget.ManagedDependent ->
        dependents
            .firstOrNull { it.id == target.id }
            ?.let { "${it.avatar} ${displayNickname(it.nickname, PERSON, lang)}" }
            ?: "👤 ${displayNickname(null, PERSON, lang)}"
}
