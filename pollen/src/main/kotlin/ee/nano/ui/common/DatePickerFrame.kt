package ee.nano.ui.common

import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotMutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.YearMonth
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import ee.nano.ui.theme.Spacing

@Composable
internal fun DatePickerFrame(
    paneTitle:        String,
    locale:           Locale,
    onDismissRequest: () -> Unit,
    confirmButton:    @Composable () -> Unit,
    dismissButton:    @Composable () -> Unit,
    content:          @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties       = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        WithPickerLocale(locale) {
            Box(
                modifier = Modifier
                    .wrapContentHeight()
                    .sizeIn(minWidth = 280.dp, maxWidth = 560.dp)
                    .semantics { this.paneTitle = paneTitle },
                propagateMinConstraints = true
            ) {
                Surface(
                    modifier       = Modifier.requiredWidth(360.dp).heightIn(max = 568.dp),
                    shape          = DatePickerDefaults.shape,
                    color          = DatePickerDefaults.colors().containerColor,
                    tonalElevation = DatePickerDefaults.TonalElevation
                ) {
                    Column(verticalArrangement = Arrangement.SpaceBetween) {
                        Box(Modifier.weight(1f, fill = false)) { content() }
                        Box(Modifier.align(Alignment.End).padding(bottom = Spacing.sm, end = 6.dp)) {
                            CompositionLocalProvider(
                                LocalContentColor provides MaterialTheme.colorScheme.primary,
                                LocalTextStyle provides MaterialTheme.typography.labelLarge
                            ) {
                                DialogButtonRows {
                                    dismissButton()
                                    confirmButton()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogButtonRows(content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val spacing = 8.dp.roundToPx()
        val rowGap = 12.dp.roundToPx()
        val rows = mutableListOf(mutableListOf<Placeable>())
        var rowWidth = 0
        measurables.forEach { measurable ->
            val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
            val row = rows.last()
            if (row.isNotEmpty() && rowWidth + spacing + placeable.width > constraints.maxWidth) {
                rows += mutableListOf(placeable)
                rowWidth = placeable.width
            } else {
                rowWidth += (if (row.isEmpty()) 0 else spacing) + placeable.width
                row += placeable
            }
        }
        rows.reverse()
        val rowWidths = rows.map { row -> row.sumOf { it.width } + spacing * (row.size - 1).coerceAtLeast(0) }
        val rowHeights = rows.map { row -> row.maxOfOrNull { it.height } ?: 0 }
        val width = max(rowWidths.max(), constraints.minWidth)
        val height = max(rowHeights.sum() + rowGap * (rows.size - 1), constraints.minHeight)
        layout(width, height) {
            var y = 0
            rows.forEachIndexed { index, row ->
                var x = width - rowWidths[index]
                row.forEach { placeable ->
                    placeable.placeRelative(x, y)
                    x += placeable.width + spacing
                }
                y += rowHeights[index] + rowGap
            }
        }
    }
}

@Composable
internal fun rememberTypedDateDigits(inputMode: Boolean, onTyped: (String) -> Unit = {}): State<String?> {
    val typed = rememberSaveable(inputMode) { mutableStateOf<String?>(null) }
    val currentOnTyped by rememberUpdatedState(onTyped)
    DisposableEffect(typed, inputMode) {
        val handle = if (inputMode) {
            val field = AtomicReference<Any?>(null)
            val mainThread = Handler(Looper.getMainLooper())
            fun record(text: String) {
                typed.value = text
                currentOnTyped(text)
            }
            Snapshot.registerApplyObserver { changed, _ ->
                val candidates = changed.filter { state -> typedDigitsOf(state) != null }
                val latched = field.get()
                val state = when {
                    latched != null -> candidates.firstOrNull { it === latched }
                    candidates.size == 1 && field.compareAndSet(null, candidates.single()) -> candidates.single()
                    else -> null
                }
                val text = state?.let(::typedDigitsOf) ?: return@registerApplyObserver
                if (Looper.myLooper() === Looper.getMainLooper()) record(text) else mainThread.post { record(text) }
            }
        } else {
            null
        }
        onDispose { handle?.dispose() }
    }
    return typed
}

private fun typedDigitsOf(state: Any): String? =
    ((state as? SnapshotMutableState<*>)?.value as? TextFieldValue)?.text
        ?.takeIf { text -> text.length <= TYPED_DATE_DIGITS && text.all(Char::isDigit) }

private const val TYPED_DATE_DIGITS = 8

internal fun isImpossibleTypedDate(digits: String): Boolean {
    if (digits.length != TYPED_DATE_DIGITS || !digits.all(Char::isDigit)) return false
    val day = digits.substring(0, 2).toInt()
    val month = digits.substring(2, 4).toInt()
    val year = digits.substring(4).toInt()
    if (month !in 1..12 || day !in 1..31) return false
    return day > YearMonth.of(year, month).lengthOfMonth()
}

@Composable
private fun WithPickerLocale(locale: Locale, content: @Composable () -> Unit) {
    val currentConfig = LocalConfiguration.current
    val context = LocalContext.current
    val localizedConfig = remember(currentConfig, locale) {
        Configuration(currentConfig).also { it.setLocale(locale) }
    }
    val localizedContext = remember(context, context.theme, localizedConfig) {
        ContextThemeWrapper(context, 0).also {
            it.applyOverrideConfiguration(localizedConfig)
            it.theme.setTo(context.theme)
        }
    }
    CompositionLocalProvider(
        LocalConfiguration provides localizedConfig,
        LocalContext provides localizedContext,
        content = content
    )
}
