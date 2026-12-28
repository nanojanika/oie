package ee.nano.ui.diary

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

internal fun Modifier.dayKeyboard(
    clickable: Boolean,
    interactionSource: MutableInteractionSource,
    focusOutline: DayFocusOutline,
    onClick: () -> Unit,
    onLongClick: () -> Unit
): Modifier = this then DayKeyboardElement(clickable, interactionSource, focusOutline, onClick, onLongClick)

@Immutable
internal data class DayFocusOutline(
    val color: Color,
    val width: Dp,
    val cornerRadius: Dp,
    val insetHorizontal: Dp = 0.dp,
    val insetVertical: Dp = 0.dp
)

private data class DayKeyboardElement(
    val clickable: Boolean,
    val interactionSource: MutableInteractionSource,
    val focusOutline: DayFocusOutline,
    val onClick: () -> Unit,
    val onLongClick: () -> Unit
) : ModifierNodeElement<DayKeyboardNode>() {
    override fun create() = DayKeyboardNode(clickable, interactionSource, focusOutline, onClick, onLongClick)

    override fun update(node: DayKeyboardNode) {
        node.update(clickable, interactionSource, focusOutline, onClick, onLongClick)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "dayKeyboard"
        properties["clickable"] = clickable
        properties["focusOutline"] = focusOutline
    }
}

private class DayKeyboardNode(
    private var clickable: Boolean,
    private var interactionSource: MutableInteractionSource,
    private var focusOutline: DayFocusOutline,
    private var onClick: () -> Unit,
    private var onLongClick: () -> Unit
) : Modifier.Node(),
    KeyInputModifierNode,
    FocusEventModifierNode,
    DrawModifierNode,
    LayoutAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    private var press: PressInteraction.Press? = null
    private var pressedKey: Key? = null
    private var longPressJob: Job? = null
    private var longPressed = false
    private var isFocused = false
    private var center = Offset.Zero

    override fun onRemeasured(size: IntSize) {
        center = Offset(size.width / 2f, size.height / 2f)
    }

    fun update(
        clickable: Boolean,
        interactionSource: MutableInteractionSource,
        focusOutline: DayFocusOutline,
        onClick: () -> Unit,
        onLongClick: () -> Unit
    ) {
        if (!clickable || interactionSource != this.interactionSource) cancelPress()
        val redraw = focusOutline != this.focusOutline
        this.clickable = clickable
        this.interactionSource = interactionSource
        this.focusOutline = focusOutline
        this.onClick = onClick
        this.onLongClick = onLongClick
        if (redraw) invalidateDraw()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = when {
        !clickable || !event.key.isDayClickKey -> false
        event.type == KeyEventType.KeyDown -> {
            if (press == null && !event.isKeyRepeat && !event.isChord) startPress(event.key)
            press != null || !event.isChord
        }
        event.type == KeyEventType.KeyUp && event.key == pressedKey -> release()
        else -> false
    }

    private fun release(): Boolean {
        val started = press ?: return false
        longPressJob?.cancel()
        press = null
        pressedKey = null
        val source = interactionSource
        coroutineScope.launch { source.emit(PressInteraction.Release(started)) }
        if (!longPressed) onClick()
        return true
    }

    override fun onPreKeyEvent(event: KeyEvent): Boolean = false

    override fun onFocusEvent(focusState: FocusState) {
        if (focusState.isFocused != isFocused) {
            isFocused = focusState.isFocused
            if (!isFocused) cancelPress()
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (isFocused && currentValueOf(LocalInputModeManager).inputMode == InputMode.Keyboard) {
            val width = focusOutline.width.toPx()
            val insetX = focusOutline.insetHorizontal.toPx() + width / 2
            val insetY = focusOutline.insetVertical.toPx() + width / 2
            drawRoundRect(
                color = focusOutline.color,
                topLeft = Offset(insetX, insetY),
                size = size.copy(width = size.width - 2 * insetX, height = size.height - 2 * insetY),
                cornerRadius = CornerRadius(focusOutline.cornerRadius.toPx() - width / 2),
                style = Stroke(width)
            )
        }
    }

    override fun onDetach() {
        press?.let { interactionSource.tryEmit(PressInteraction.Cancel(it)) }
        press = null
        pressedKey = null
        longPressJob = null
        isFocused = false
    }

    private fun startPress(key: Key) {
        val started = PressInteraction.Press(center)
        press = started
        pressedKey = key
        longPressed = false
        val source = interactionSource
        coroutineScope.launch { source.emit(started) }
        val timeout = currentValueOf(LocalViewConfiguration).longPressTimeoutMillis.milliseconds
        longPressJob = coroutineScope.launch {
            delay(timeout)
            longPressed = true
            onLongClick()
        }
    }

    private fun cancelPress() {
        val started = press ?: return
        longPressJob?.cancel()
        press = null
        pressedKey = null
        val source = interactionSource
        if (isAttached) coroutineScope.launch { source.emit(PressInteraction.Cancel(started)) }
    }
}

private val Key.isDayClickKey: Boolean
    get() = when (this) {
        Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar -> true
        else -> false
    }

private val KeyEvent.isChord: Boolean
    get() = isCtrlPressed || isAltPressed || isMetaPressed

internal expect val KeyEvent.isKeyRepeat: Boolean
