package ee.nano.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

internal const val CONTEXT_MENU_TAG = "context-menu"

private const val LEAST_ROWS_SHOWN = 3
private val MENU_WINDOW_MARGIN = 48.dp
private val MENU_LEAST_HEIGHT = MIN_TOUCH_TARGET * LEAST_ROWS_SHOWN
private val SCROLL_THUMB_WIDTH = 4.dp

@Composable
internal fun ContextMenuChip(
    value: String,
    nameKey: String,
    open: Boolean,
    onOpenChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    rows: @Composable ColumnScope.() -> Unit
) {
    val lang = LocalAppLanguage.current
    val spoken = "${AppStrings.get(nameKey, lang)} $value"
    if (!enabled) {
        ContextValueChip(value, modifier.semantics { contentDescription = spoken })
        return
    }
    val state = AppStrings.get(if (open) "context.menu_open" else "context.menu_closed", lang)
    val action = AppStrings.get("context.open_options", lang)
    val focusRequester = remember { FocusRequester() }
    var wasOpen by remember { mutableStateOf(open) }
    var chipBottom by remember { mutableIntStateOf(0) }
    LaunchedEffect(open) {
        if (wasOpen && !open) focusRequester.requestFocus()
        wasOpen = open
    }

    Box(modifier = modifier.onGloballyPositioned { chipBottom = it.positionInWindow().y.toInt() + it.size.height }) {
        ContextChip(
            text = value,
            expanded = open,
            onToggleExpanded = { onOpenChanged(!open) },
            modifier = Modifier
                .focusRequester(focusRequester)
                .semantics {
                    contentDescription = spoken
                    stateDescription = state
                    onClick(label = action) {
                        onOpenChanged(!open)
                        true
                    }
                },
            textModifier = Modifier.describedByParent()
        )
        val scrollState = rememberScrollState()
        DropdownMenu(
            expanded = open,
            onDismissRequest = { onOpenChanged(false) },
            scrollState = scrollState,
            border = standardCardBorder(),
            modifier = Modifier
                .testTag(CONTEXT_MENU_TAG)
                .heightIn(max = heightBelow(chipBottom))
                .scrollThumb(scrollState, MaterialTheme.colorScheme.outline),
            content = rows
        )
    }
}

@Composable
private fun heightBelow(chipBottom: Int): Dp {
    val density = LocalDensity.current
    val bars = WindowInsets.systemBars
    val systemBars = bars.getTop(density) + bars.getBottom(density)
    return with(density) { menuHeightLimit(rememberWindowHeight(), chipBottom.toDp(), systemBars.toDp()) }
}

internal fun menuHeightLimit(windowHeight: Dp, chipBottom: Dp, systemBars: Dp): Dp =
    (windowHeight - systemBars - chipBottom - MENU_WINDOW_MARGIN).coerceAtLeast(MENU_LEAST_HEIGHT)

private fun Modifier.scrollThumb(state: ScrollState, color: Color): Modifier = drawWithContent {
    drawContent()
    if (state.maxValue in 1 until Int.MAX_VALUE) {
        val content = size.height + state.maxValue
        val thumb = Size(SCROLL_THUMB_WIDTH.toPx(), size.height * size.height / content)
        drawRect(color, topLeft = Offset(size.width - thumb.width, size.height * state.value / content), size = thumb)
    }
}
