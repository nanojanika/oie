package ee.nano.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import ee.nano.ui.theme.Spacing

fun Modifier.checkableMenuItem(checked: Boolean): Modifier = semantics {
    role = Role.Checkbox
    toggleableState = ToggleableState(checked)
}

fun Modifier.selectedMenuItem(selected: Boolean): Modifier = semantics { this.selected = selected }

@Composable
internal fun CheckboxMenuItem(label: String, checked: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.size(18.dp))
                Text(label, style = MaterialTheme.typography.labelSmall)
            }
        },
        onClick        = onClick,
        modifier       = modifier.checkableMenuItem(checked),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
    )
}
