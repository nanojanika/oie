package ee.nano.data.repository

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import kotlinx.io.RawSink
import kotlinx.io.asSink
import java.io.File

class AndroidCsvFilePlatform(context: Context) : CsvFilePlatform {

    private val context = context.applicationContext

    override fun shareUriFor(path: String): String =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(path)).toString()

    override fun openDocument(documentUri: String): RawSink? =
        context.contentResolver.openOutputStream(Uri.parse(documentUri), DOCUMENT_WRITE_MODE)?.asSink()

    internal companion object {
        const val DOCUMENT_WRITE_MODE = "wt"
    }

    override fun deleteDocument(documentUri: String): Boolean =
        DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(documentUri))
}
