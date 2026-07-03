package ee.nano.ui.common

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedAssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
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
    onEditControls: (() -> Unit)? = null
) {
    val lang = LocalAppLanguage.current
    val person = personLabel(selectedContext.activePerson, profile, linkedChildren, dependents)
    val period = selectedContext.dateRange.takeIf { it.isComplete }
        ?.let { "${isoToShortDisplay(it.startIso.orEmpty())}-${isoToShortDisplay(it.endIso.orEmpty())}" }
        ?: AppStrings.get("context.no_period", lang)
    val place = selectedContext.station.name(lang)
    val announcement = buildString {
        append("${AppStrings.get("context.summary_cd", lang)}: ")
        append("${AppStrings.get("context.person", lang)} $person, ")
        append("${AppStrings.get("context.period", lang)} $period")
        if (showPlace) append(", ${AppStrings.get("context.place", lang)} $place")
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .semantics { contentDescription = announcement }
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ElevatedAssistChip(
            onClick = { onEditControls?.invoke() },
            label = { Text("${AppStrings.get("context.person", lang)}: $person") }
        )
        AssistChip(
            onClick = { onEditControls?.invoke() },
            label = { Text("${AppStrings.get("context.period", lang)}: $period") }
        )
        if (showPlace) {
            AssistChip(
                onClick = { onEditControls?.invoke() },
                label = { Text("${AppStrings.get("context.place", lang)}: $place") }
            )
        }
        if (onEditControls != null) {
            TextButton(onClick = onEditControls) {
                Text(
                    text = AppStrings.get("context.edit", lang),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

private fun personLabel(
    target: PersonTarget,
    profile: UserProfile,
    linkedChildren: List<LinkedChild>,
    dependents: List<DependentPerson>
): String = when (target) {
    PersonTarget.Self -> "${profile.avatar} ${profile.nickname.ifBlank { "Minu" }}"
    is PersonTarget.LinkedChild -> linkedChildren
        .firstOrNull { it.uid == target.uid }
        ?.let { "${it.avatar} ${it.nickname}" }
        ?: target.uid
    is PersonTarget.ManagedDependent -> dependents
        .firstOrNull { it.id == target.id }
        ?.let { "${it.avatar} ${it.nickname}" }
        ?: target.id
}
