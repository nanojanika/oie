package ee.nano.ui.navigation

import ee.nano.ui.common.PlatformBackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@Composable
internal fun AccountDeletionGate(running: Boolean, content: @Composable () -> Unit) {
    if (running) AccountDeletionProgressScreen() else content()
}

@Composable
internal fun SectionRestartOnDeletionEffect(running: Boolean, onRestart: () -> Unit) {
    val currentOnRestart by rememberUpdatedState(onRestart)
    LaunchedEffect(running) { if (running) currentOnRestart() }
}

@Composable
internal fun AccountDeletionProgressScreen(modifier: Modifier = Modifier) {
    val text = AppStrings.get("settings.account.deleting", LocalAppLanguage.current)
    PlatformBackHandler { }
    Surface(
        modifier = modifier.fillMaxSize().semantics { paneTitle = text },
        color    = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier            = Modifier.fillMaxSize().safeDrawingPadding().padding(Spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.lg, Alignment.CenterVertically)
        ) {
            CircularProgressIndicator()
            Text(
                text      = text,
                style     = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
        }
    }
}
