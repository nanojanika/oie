package ee.nano.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

internal const val INFO_ICON_TAG = "info-icon"
internal const val INFO_ICON_OPEN_TAG = "info-icon-open"
private val INFO_ICON_SIZE = 20.dp

@Composable
fun InfoButton(
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null
) {
    IconButton(onClick = onClick, modifier = modifier.infoSemantics(description, expanded)) {
        InfoIcon(open = expanded == true)
    }
}

@Composable
fun LabelledInfoButton(
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null,
    label: @Composable (Modifier) -> Unit
) {
    Row(
        modifier = modifier
            .defaultMinSize(minWidth = MIN_TOUCH_TARGET, minHeight = MIN_TOUCH_TARGET)
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .infoSemantics(description, expanded)
            .padding(end = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        label(Modifier.weight(1f, fill = false).describedByParent())
        InfoIcon(open = expanded == true)
    }
}

@Composable
private fun InfoIcon(open: Boolean) {
    Icon(
        imageVector = if (open) Icons.Filled.Info else Icons.Outlined.Info,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(INFO_ICON_SIZE).testTag(if (open) INFO_ICON_OPEN_TAG else INFO_ICON_TAG)
    )
}

@Composable
private fun Modifier.infoSemantics(description: String, expanded: Boolean?): Modifier {
    val lang = LocalAppLanguage.current
    val state = expanded?.let { AppStrings.get(if (it) "a11y.expanded" else "a11y.collapsed", lang) }
    return semantics {
        contentDescription = description
        if (state != null) stateDescription = state
    }
}
