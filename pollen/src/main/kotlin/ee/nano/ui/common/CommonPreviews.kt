package ee.nano.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenStation
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import java.util.Locale

@PreviewLightDark
@Composable
private fun UndoSnackbarPreview() {
    PollenPreviewTheme {
        val lang = LocalAppLanguage.current
        val city = PollenStation.fromIdOrDefault(SAMPLE_STATION).name(lang)
        Box(Modifier.fillMaxWidth().height(120.dp)) {
            UndoSnackbar(
                message     = String.format(Locale.ROOT, AppStrings.get("undo.location_changed", lang), city),
                actionLabel = AppStrings.get("undo.action", lang),
                onUndo      = {}
            )
        }
    }
}

private const val SAMPLE_STATION = 23
