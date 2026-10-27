package ee.nano.ui.analysis

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun rememberCsvExportPlatform(
    onSaveResult: (String?) -> Unit
): CsvExportPlatform {
    val context = LocalContext.current
    val currentOnSaveResult = rememberUpdatedState(onSaveResult)
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> currentOnSaveResult.value(uri?.toString()) }

    return remember(context, launcher) {
        object : CsvExportPlatform {
            override fun launchSave(fileName: String) = launcher.launch(fileName)

            override fun confirmSaved(documentUri: String, onOutcome: (SaveOutcome) -> Unit) = onOutcome(SaveOutcome.SAVED)

            override fun share(contentUri: String, subject: String, chooserTitle: String): Boolean =
                runCatching {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/csv"
                        putExtra(Intent.EXTRA_STREAM, Uri.parse(contentUri))
                        putExtra(Intent.EXTRA_SUBJECT, subject)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, chooserTitle))
                }.isSuccess

            override fun showMessage(message: String, long: Boolean) {
                Toast.makeText(
                    context.applicationContext,
                    message,
                    if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
}
