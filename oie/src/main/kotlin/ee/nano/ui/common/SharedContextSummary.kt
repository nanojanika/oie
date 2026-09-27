package ee.nano.ui.common

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedAssistChip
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
import androidx.compose.ui.unit.sp
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@Composable
fun SharedContextSummary(
    selectedContext: SelectedAppContext,
    profile: UserProfile,
    linkedChildren: List<LinkedChild>,
    dependents: List<DependentPerson>,
    showPlace: Boolean,
    modifier: Modifier = Modifier,
    showPerson: Boolean = true,
    showPeriod: Boolean = true,
    useForecastDates: Boolean = false,
    onEditControls: (() -> Unit)? = null
) {
    val lang = LocalAppLanguage.current
    val labels = contextSummaryLabels(
        selectedContext = selectedContext,
        profile = profile,
        linkedChildren = linkedChildren,
        dependents = dependents,
        showPlace = showPlace,
        lang = lang,
        useForecastDates = useForecastDates
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .semantics { contentDescription = labels.announcement }
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showPerson) {
            ElevatedAssistChip(
                onClick = { onEditControls?.invoke() },
                label = { Text(labels.personPrefixed) }
            )
        }
        if (showPeriod) {
            AssistChip(
                onClick = { onEditControls?.invoke() },
                label = { Text(labels.periodPrefixed) }
            )
        }
        if (showPlace) {
            AssistChip(
                onClick = { onEditControls?.invoke() },
                label = { Text(labels.placePrefixed) }
            )
        }
    }
}

@Composable
fun CompactSharedContextSummary(
    selectedContext: SelectedAppContext,
    profile: UserProfile? = null,
    linkedChildren: List<LinkedChild> = emptyList(),
    dependents: List<DependentPerson> = emptyList(),
    showPlace: Boolean,
    modifier: Modifier = Modifier,
    showPerson: Boolean = true,
    showPeriod: Boolean = true,
    useForecastDates: Boolean = false,
    onExpandControls: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val labels = contextSummaryLabels(
        selectedContext = selectedContext,
        profile = profile,
        linkedChildren = linkedChildren,
        dependents = dependents,
        showPlace = showPlace,
        lang = lang,
        useForecastDates = useForecastDates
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
                label = { CompactChipText(labels.periodValue) }
            )
        }
        if (showPlace) {
            AssistChip(
                onClick = onExpandControls,
                label = { CompactChipText(labels.placeValue) }
            )
        }
    }
}

@Composable
private fun CompactChipText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

private data class ContextSummaryLabels(
    val personPrefixed: String,
    val periodPrefixed: String,
    val placePrefixed: String,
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
    lang: AppLanguage,
    useForecastDates: Boolean = false
): ContextSummaryLabels {
    val person = personLabel(selectedContext.activePerson, profile, linkedChildren, dependents, lang)
    val dateRange = if (useForecastDates) selectedContext.forecastDateRange else selectedContext.dateRange
    val selectedPeriod = if (!selectedContext.useCustomRange && !useForecastDates) {
        selectedContext.dateRangePreset.label(lang)
    } else {
        dateRange.takeIf { it.isComplete }
            ?.let { "${isoToShortDisplay(it.startIso.orEmpty())}-${isoToShortDisplay(it.endIso.orEmpty())}" }
    }
    val period = selectedPeriod ?: AppStrings.get("context.no_period", lang)
    val place = selectedContext.station.name(lang)
    
    val personPrefixed = "${AppStrings.get("context.person", lang)}: $person"
    val periodPrefixed = "${AppStrings.get("context.period", lang)}: $period"
    val placePrefixed = "${AppStrings.get("context.place", lang)}: $place"
    
    val announcement = buildString {
        append("${AppStrings.get("context.summary_cd", lang)}: ")
        append("${AppStrings.get("context.person", lang)} $person, ")
        append("${AppStrings.get("context.period", lang)} $period")
        if (showPlace) append(", ${AppStrings.get("context.place", lang)} $place")
    }

    return ContextSummaryLabels(
        personPrefixed = personPrefixed,
        periodPrefixed = periodPrefixed,
        placePrefixed = placePrefixed,
        personValue = person,
        periodValue = compactPeriodLabel(selectedPeriod, lang),
        placeValue = place,
        announcement = announcement
    )
}

internal fun compactPeriodLabel(selectedPeriod: String?, lang: AppLanguage): String =
    selectedPeriod
        ?: "${AppStrings.get("context.period", lang)}: ${AppStrings.get("context.no_period", lang)}"

private fun personLabel(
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
            "${profile?.avatar ?: "👤"} ${profile?.nickname?.ifBlank { null } ?: AppStrings.get("oie.mine", lang)}"
        }
    }
    is PersonTarget.LinkedChild -> linkedChildren
        .firstOrNull { it.uid == target.uid }
        ?.let { "${it.avatar} ${it.nickname}" }
        ?: target.uid
    is PersonTarget.ManagedDependent -> dependents
        .firstOrNull { it.id == target.id }
        ?.let { "${it.avatar} ${it.nickname}" }
        ?: target.id
}
