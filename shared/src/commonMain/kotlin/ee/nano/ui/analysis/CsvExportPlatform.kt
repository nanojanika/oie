package ee.nano.ui.analysis

import androidx.compose.runtime.Composable

internal interface CsvExportPlatform {
    fun launchSave(fileName: String)

    fun confirmSaved(documentUri: String, onOutcome: (SaveOutcome) -> Unit)

    fun share(contentUri: String, subject: String, chooserTitle: String): Boolean
    fun showMessage(message: String, long: Boolean = false)
}

internal enum class SaveOutcome { SAVED, CANCELLED, FAILED }

@Composable
internal expect fun rememberCsvExportPlatform(
    onSaveResult: (String?) -> Unit
): CsvExportPlatform
