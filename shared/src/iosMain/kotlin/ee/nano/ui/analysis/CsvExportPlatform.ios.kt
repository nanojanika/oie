package ee.nano.ui.analysis

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.rememberAccessibilityAnnouncer
import ee.nano.util.iosShareRootPath
import platform.Foundation.NSURL
import platform.Foundation.NSUUID

@Composable
internal actual fun rememberCsvExportPlatform(
    onSaveResult: (String?) -> Unit
): CsvExportPlatform {
    val currentOnSaveResult = rememberUpdatedState(onSaveResult)
    val host = LocalUIViewController.current
    val undo = LocalUndoController.current
    val announce = rememberAccessibilityAnnouncer()
    return remember(host, undo, announce) {
        object : CsvExportPlatform {
            override fun launchSave(fileName: String) = currentOnSaveResult.value(saveFileUrl(fileName))

            override fun confirmSaved(documentUri: String, onOutcome: (SaveOutcome) -> Unit) {
                var reported = false
                val presented = IosShareSheet.present(host, documentUri, subject = null) { finish ->
                    val outcome = saveOutcomeOf(finish)
                    if (!reported && outcome != null) {
                        reported = true
                        onOutcome(outcome)
                    }
                }
                if (!presented) onOutcome(SaveOutcome.FAILED)
            }

            override fun share(contentUri: String, subject: String, chooserTitle: String): Boolean =
                IosShareSheet.present(host, contentUri, subject)

            override fun showMessage(message: String, long: Boolean) {
                undo.notify(message)
                announce(message)
            }
        }
    }
}

private fun saveFileUrl(fileName: String): String? =
    NSURL.fileURLWithPath("${iosShareRootPath()}/${NSUUID().UUIDString.lowercase()}/$fileName").absoluteString
