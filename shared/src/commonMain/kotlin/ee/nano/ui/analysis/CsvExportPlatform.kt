package ee.nano.ui.analysis

import androidx.compose.runtime.Composable

internal interface CsvExportPlatform {
    fun launchSave(fileName: String)
    fun share(contentUri: String, subject: String, chooserTitle: String): Boolean
    fun showMessage(message: String, long: Boolean = false)
}

@Composable
internal expect fun rememberCsvExportPlatform(
    onSaveResult: (String?) -> Unit
): CsvExportPlatform
