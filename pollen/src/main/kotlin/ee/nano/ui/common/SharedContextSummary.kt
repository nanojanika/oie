package ee.nano.ui.common

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.NicknameKind
import ee.nano.util.displayNickname

@Composable
fun CompactSharedContextSummary(
    selectedContext: SelectedAppContext,
    modifier: Modifier = Modifier,
    profile: UserProfile? = null,
    linkedChildren: List<LinkedChild> = emptyList(),
    dependents: List<DependentPerson> = emptyList(),
    showPlace: Boolean,
    showPerson: Boolean = true,
    showPeriod: Boolean = true,
    shownPeriod: ShownPeriod? = null,
    onExpandControls: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val labels = contextSummaryLabels(
        selectedContext = shownPeriod?.range?.takeIf { it.isComplete }
            ?.let { selectedContext.copy(dateRange = it) } ?: selectedContext,
        profile = profile,
        linkedChildren = linkedChildren,
        dependents = dependents,
        showPlace = showPlace,
        lang = lang
    )

    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .semantics { contentDescription = labels.announcement },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showPerson) {
            AssistChip(
                onClick = onExpandControls,
                border = outlinedAssistChipBorder(),
                label = { CompactChipText(labels.personValue) },
                trailingIcon = {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(10.dp),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                    )
                }
            )
        }
        if (showPeriod) {
            AssistChip(
                onClick = onExpandControls,
                border = outlinedAssistChipBorder(),
                label = { CompactChipText(labels.periodValue) }
            )
        }
        if (showPlace) {
            AssistChip(
                onClick = onExpandControls,
                border = outlinedAssistChipBorder(),
                label = { CompactChipText(labels.placeValue) }
            )
        }
    }
}

@Composable
private fun CompactChipText(text: String) {
    Text(
        text = text,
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

private fun contextSummaryLabels(
    selectedContext: SelectedAppContext,
    profile: UserProfile?,
    linkedChildren: List<LinkedChild>,
    dependents: List<DependentPerson>,
    showPlace: Boolean,
    lang: AppLanguage
): ContextSummaryLabels {
    val person = personLabel(selectedContext.activePerson, profile, linkedChildren, dependents, lang)
    val selectedPeriod = if (!selectedContext.useCustomRange) {
        selectedContext.dateRangePreset.label(lang)
    } else {
        selectedContext.dateRange.takeIf { it.isComplete }
            ?.let { "${isoToShortDisplay(it.startIso.orEmpty())}-${isoToShortDisplay(it.endIso.orEmpty())}" }
    }
    val period = selectedPeriod ?: AppStrings.get("context.no_period", lang)
    val place = selectedContext.station.name(lang)
    
    val announcement = buildString {
        append("${AppStrings.get("context.summary_cd", lang)}: ")
        append("${AppStrings.get("context.person", lang)} $person, ")
        append("${AppStrings.get("context.period", lang)} $period")
        if (showPlace) append(", ${AppStrings.get("context.place", lang)} $place")
    }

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
    is PersonTarget.LinkedChild -> linkedChildren
        .firstOrNull { it.uid == target.uid }
        ?.let { "${it.avatar} ${displayNickname(it.nickname, NicknameKind.CHILD, lang)}" }
        ?: "👤 ${displayNickname(null, NicknameKind.CHILD, lang)}"
    is PersonTarget.ManagedDependent -> dependents
        .firstOrNull { it.id == target.id }
        ?.let { "${it.avatar} ${displayNickname(it.nickname, NicknameKind.PERSON, lang)}" }
        ?: "👤 ${displayNickname(null, NicknameKind.PERSON, lang)}"
}
