package ee.nano.ui.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

val MIN_TOUCH_TARGET = 48.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChipWithTrailingAction(
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    onLongAction: (() -> Unit)? = null,
    onLongActionLabel: String? = null,
    actionTestTag: String? = null,
    chip: @Composable () -> Unit
) {
    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        chip()
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .offset(x = TRAILING_ACTION_OVERHANG)
                .size(MIN_TOUCH_TARGET)
                .then(actionTestTag?.let { Modifier.testTag(it) } ?: Modifier)
                .combinedClickable(
                    interactionSource = null,
                    indication = ripple(bounded = false, radius = 20.dp),
                    role = Role.Button,
                    onLongClickLabel = onLongActionLabel,
                    onLongClick = onLongAction ?: {},
                    onClick = onAction
                )
                .semantics { contentDescription = actionLabel }
        )
    }
}

val TRAILING_ACTION_OVERHANG = 6.dp
