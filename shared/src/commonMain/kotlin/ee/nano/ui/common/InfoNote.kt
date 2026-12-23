package ee.nano.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ee.nano.ui.theme.Spacing

internal const val INFO_NOTE_WARNING_TAG = "info-note-warning"
private val WARNING_ICON_SIZE = 20.dp

@Composable
fun InfoNote(text: String, modifier: Modifier = Modifier, warning: Boolean = false) {
    InfoNote(modifier = modifier, warning = warning) { Text(text) }
}

@Composable
fun InfoNote(
    modifier: Modifier = Modifier,
    warning: Boolean = false,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Column(
            modifier = Modifier.padding(
                start = Spacing.md,
                top = Spacing.md,
                end = Spacing.md,
                bottom = if (action == null) Spacing.md else 0.dp
            )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                if (warning) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = LocalContentColor.current,
                        modifier = Modifier.size(WARNING_ICON_SIZE).testTag(INFO_NOTE_WARNING_TAG)
                    )
                }
                ProvideTextStyle(MaterialTheme.typography.bodySmall) {
                    Column(
                        modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {},
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                        content = content
                    )
                }
            }
            if (action != null) Column(modifier = Modifier.align(Alignment.End)) { action() }
        }
    }
}
