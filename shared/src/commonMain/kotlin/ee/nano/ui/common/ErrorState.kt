package ee.nano.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.Spacing

@Composable
fun ErrorState(kind: RemoteErrorKind, modifier: Modifier = Modifier, onRetry: () -> Unit) {
    val lang = LocalAppLanguage.current
    Box(
        modifier         = modifier.fillMaxSize().padding(Spacing.xxl),
        contentAlignment = Alignment.Center
    ) {
        ErrorMessage(message = AppStrings.get(errorStateMessageKey(kind), lang), onRetry = onRetry)
    }
}

@Composable
fun ErrorMessage(message: String, modifier: Modifier = Modifier, onRetry: () -> Unit) {
    val lang = LocalAppLanguage.current
    Column(
        modifier            = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        Text("⚠️", fontSize = EmojiSize.Hero)
        Text(
            text       = AppStrings.get("error.title", lang),
            style      = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign  = TextAlign.Center
        )
        Text(
            text      = message,
            style     = MaterialTheme.typography.bodySmall,
            color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(Spacing.xs))
        Button(onClick = onRetry, shape = MaterialTheme.shapes.small) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Spacing.sm))
            Text(AppStrings.get("error.retry", lang))
        }
    }
}

internal const val SOURCE_SERVER_ERROR_KEY = "pollen.error.source_server"

internal fun sourceAwareErrorMessageKey(kind: RemoteErrorKind, sourceServerFailure: Boolean): String =
    if (sourceServerFailure) SOURCE_SERVER_ERROR_KEY else errorStateMessageKey(kind)

internal fun errorStateMessageKey(kind: RemoteErrorKind): String = when (kind) {
    RemoteErrorKind.OFFLINE -> "error.offline"
    RemoteErrorKind.SERVER -> "error.server"
}
