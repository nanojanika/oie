package ee.nano.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp

fun Modifier.opensOnTap(actionLabel: String, enabled: Boolean = true, onOpen: () -> Unit): Modifier =
    if (enabled) clickable(onClickLabel = actionLabel, role = Role.Button, onClick = onOpen) else this

@Composable
fun RowOpensIcon(icon: ImageVector, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = modifier.minimumInteractiveComponentSize().size(size)
    )
}
