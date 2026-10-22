@file:OptIn(ExperimentalUuidApi::class)

package ee.nano.data.repository

import ee.nano.domain.repository.ICsvFileWriter
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.io.RawSink
import kotlinx.io.buffered
import kotlinx.io.writeString
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

interface CsvFilePlatform {
    fun shareUriFor(path: String): String

    fun openDocument(documentUri: String): RawSink?

    fun deleteDocument(documentUri: String): Boolean
}

class CsvFileWriterImpl(
    private val files: CacheFileSystem,
    private val platform: CsvFilePlatform,
    private val io: CoroutineDispatcher,
    private val newShareFolderName: () -> String = { Uuid.random().toString() },
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : ICsvFileWriter {

    private val shareRoot = SHARE_DIR

    override suspend fun writeShareFile(fileName: String, csv: String): String? = withContext(io) {
        if (!isPlainFileName(fileName)) {
            AppLog.w(TAG, "share csv name not a plain file name")
            return@withContext null
        }
        val dir = childPath(shareRoot, newShareFolderName())
        try {
            removeOldShares()
            files.mkdirs(dir)
            val file = childPath(dir, shortened(fileName))
            val partial = file + PARTIAL_SUFFIX
            files.writeText(partial, csv)
            if (!files.rename(partial, file)) throw IOException("share csv not renamed")
            platform.shareUriFor(files.absolutePath(file))
        } catch (e: CancellationException) {
            files.deleteRecursively(dir)
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "share csv not written", e)
            files.deleteRecursively(dir)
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
            platform.openDocument(documentUri)?.use { sink -> writeUtf8(sink, csv) }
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

    private fun writeUtf8(sink: RawSink, csv: String) {
        val buffered = sink.buffered()
        buffered.writeString(csv)
        buffered.flush()
    }

    private fun removeOldShares() {
        val cutoff = nowMillis() - SHARE_KEEP_MS
        files.list(shareRoot).map { childPath(shareRoot, it) }
            .filter { (files.lastModifiedMillis(it) ?: 0L) < cutoff }
            .forEach { files.deleteRecursively(it) }
        files.list(CacheFileSystem.ROOT).filter { files.isFile(it) && it.substringAfterLast('.', "") == "csv" }
            .forEach { files.delete(it) }
    }

    private fun isPlainFileName(fileName: String): Boolean =
        fileName.isNotBlank() && fileName.substringAfterLast('/') == fileName && fileName != "." && fileName != ".."

    private fun shortened(fileName: String): String {
        if (fileName.encodeToByteArray().size <= MAX_NAME_BYTES) return fileName
        val ext = fileName.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        val base = StringBuilder()
        val stem = fileName.removeSuffix(ext)
        var i = 0
        while (i < stem.length) {
            val pair = stem[i].isHighSurrogate() && i + 1 < stem.length && stem[i + 1].isLowSurrogate()
            val next = stem.substring(i, i + if (pair) 2 else 1)
            if ((base.toString() + next + ext).encodeToByteArray().size > MAX_NAME_BYTES) break
            base.append(next)
            i += next.length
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
