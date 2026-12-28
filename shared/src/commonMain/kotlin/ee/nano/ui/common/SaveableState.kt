package ee.nano.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import kotlin.enums.enumEntries

internal inline fun <reified T : Enum<T>> enumStateSaver(): Saver<MutableState<T>, String> = Saver(
    save = { state -> state.value.name },
    restore = { name -> enumEntries<T>().firstOrNull { it.name == name }?.let { mutableStateOf(it) } }
)

internal fun <T : Any> setStateSaver(): Saver<MutableState<Set<T>>, Any> = Saver(
    save = { state -> ArrayList<Any>(state.value) },
    restore = { saved ->
        @Suppress("UNCHECKED_CAST")
        mutableStateOf((saved as List<T>).toCollection(LinkedHashSet()))
    }
)

@Composable
internal fun ClearWhenTurnedReadOnly(readOnly: Boolean, clear: () -> Unit) {
    val currentClear by rememberUpdatedState(clear)
    val wasReadOnly = remember { booleanArrayOf(readOnly) }
    LaunchedEffect(readOnly) {
        if (readOnly && !wasReadOnly[0]) currentClear()
        wasReadOnly[0] = readOnly
    }
}
