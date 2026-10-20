package ee.nano.data.repository

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import ee.nano.domain.repository.ICsvFileWriter
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID

interface CsvFilePlatform {
    fun shareUriFor(file: File): String

    fun openDocument(documentUri: String): OutputStream?

    fun deleteDocument(documentUri: String): Boolean
}

class AndroidCsvFilePlatform(context: Context) : CsvFilePlatform {

    private val context = context.applicationContext

    override fun shareUriFor(file: File): String =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file).toString()

    override fun openDocument(documentUri: String): OutputStream? =
        context.contentResolver.openOutputStream(Uri.parse(documentUri), DOCUMENT_WRITE_MODE)

    internal companion object {
        const val DOCUMENT_WRITE_MODE = "wt"
    }

    override fun deleteDocument(documentUri: String): Boolean =
        DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(documentUri))
}

class CsvFileWriterImpl(
    private val cacheDir: File,
    private val platform: CsvFilePlatform,
    private val io: CoroutineDispatcher,
    private val newShareFolderName: () -> String = { UUID.randomUUID().toString() },
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : ICsvFileWriter {

    private val shareRoot = File(cacheDir, SHARE_DIR)

    override suspend fun writeShareFile(fileName: String, csv: String): String? = withContext(io) {
        if (!isPlainFileName(fileName)) {
            AppLog.w(TAG, "share csv name not a plain file name")
            return@withContext null
        }
        val dir = File(shareRoot, newShareFolderName())
        try {
            removeOldShares()
            dir.mkdirs()
            val file = File(dir, shortened(fileName))
            val partial = File(dir, file.name + PARTIAL_SUFFIX)
            partial.outputStream().use { writeUtf8(it, csv) }
            if (!partial.renameTo(file)) throw IOException("share csv not renamed")
            platform.shareUriFor(file)
        } catch (e: CancellationException) {
            dir.deleteRecursively()
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "share csv not written", e)
            dir.deleteRecursively()
            null
        }
    }

    override suspend fun deleteOldShareFiles() {
        withContext(io) {
            try {
                removeOldShares()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "old share csvs not swept", e)
            }
        }
    }

    override suspend fun writeDocument(documentUri: String, csv: String): Boolean = withContext(io) {
        try {
            platform.openDocument(documentUri)?.use { stream -> writeUtf8(stream, csv) }
                ?: error("Document provider returned no output stream")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "picked document not written", e)
            false
        }
    }

    override suspend fun deleteDocument(documentUri: String): Boolean = withContext(io) {
        try {
            platform.deleteDocument(documentUri).also { deleted ->
                if (!deleted) AppLog.w(TAG, "picked document not deleted")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "picked document not deleted", e)
            false
        }
    }

    private fun writeUtf8(stream: OutputStream, csv: String) {
        val writer = stream.writer(Charsets.UTF_8)
        writer.write(csv)
        writer.flush()
    }

    private fun removeOldShares() {
        val cutoff = nowMillis() - SHARE_KEEP_MS
        shareRoot.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.deleteRecursively() }
        cacheDir.listFiles()?.filter { it.isFile && it.extension == "csv" }?.forEach { it.delete() }
    }

    private fun isPlainFileName(fileName: String): Boolean =
        fileName.isNotBlank() && File(fileName).name == fileName && fileName != "." && fileName != ".."

    private fun shortened(fileName: String): String {
        if (fileName.toByteArray(Charsets.UTF_8).size <= MAX_NAME_BYTES) return fileName
        val ext = fileName.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        val base = StringBuilder()
        for (codePoint in fileName.removeSuffix(ext).codePoints().toArray()) {
            val next = String(Character.toChars(codePoint))
            if ((base.toString() + next + ext).toByteArray(Charsets.UTF_8).size > MAX_NAME_BYTES) break
            base.append(next)
        }
        return base.toString() + ext
    }

    internal companion object {
        const val TAG = "CsvFileWriter"
        const val SHARE_DIR = "share"

        const val SHARE_KEEP_MS = 60 * 60 * 1000L

        const val MAX_NAME_BYTES = 200

        const val PARTIAL_SUFFIX = ".tmp"
    }
}
