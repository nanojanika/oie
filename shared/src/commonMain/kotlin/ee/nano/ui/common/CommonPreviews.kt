package ee.nano.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.RemoteErrorKind
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.util.formatTemplate

@PreviewLightDark
@Composable
private fun UndoSnackbarPreview() {
    PollenPreviewTheme {
        val lang = LocalAppLanguage.current
        val city = PollenStation.fromIdOrDefault(SAMPLE_STATION).name(lang)
        Box(Modifier.fillMaxWidth().height(120.dp)) {
            UndoSnackbar(
                message     = formatTemplate(AppStrings.get("undo.location_changed", lang), city),
                actionLabel = AppStrings.get("undo.action", lang),
                onUndo      = {}
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun LoadingStatePreview() {
    PollenPreviewTheme {
        LoadingState(Modifier.height(240.dp))
    }
}

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@Composable
private fun ErrorStateOfflinePreview() {
    PollenPreviewTheme {
        ErrorState(kind = RemoteErrorKind.OFFLINE, modifier = Modifier.height(480.dp), onRetry = {})
    }
}

@PreviewLightDark
@Composable
private fun ErrorStateServerPreview() {
    PollenPreviewTheme {
        ErrorState(kind = RemoteErrorKind.SERVER, modifier = Modifier.height(480.dp), onRetry = {})
    }
}

private const val SAMPLE_STATION = 23
