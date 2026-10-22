package ee.nano.ui.analysis

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

@Composable
internal actual fun rememberCsvExportPlatform(
    onSaveResult: (String?) -> Unit
): CsvExportPlatform {
    val currentOnSaveResult = rememberUpdatedState(onSaveResult)
    return remember {
        object : CsvExportPlatform {
            override fun launchSave(fileName: String) = currentOnSaveResult.value(null)
            override fun share(contentUri: String, subject: String, chooserTitle: String) = false
            override fun showMessage(message: String, long: Boolean) = Unit
        }
    }
}
