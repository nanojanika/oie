package ee.nano.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.LifecycleStartEffect

@Composable
fun AppForegroundEffect(onForeground: () -> Unit) {
    val current by rememberUpdatedState(onForeground)
    LifecycleStartEffect(Unit) {
        current()
        onStopOrDispose { }
    }
}
