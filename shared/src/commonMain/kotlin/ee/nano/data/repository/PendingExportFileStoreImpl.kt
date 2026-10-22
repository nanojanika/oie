package ee.nano.data.repository

import ee.nano.domain.repository.IPendingExportFileStore
import ee.nano.util.AppLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

class PendingExportFileStoreImpl(private val files: CacheFileSystem, private val io: CoroutineDispatcher) : IPendingExportFileStore {

    private val dir = DIR_NAME

    override suspend fun write(fileName: String, csv: String): Boolean = withContext(io) {
        val file = fileFor(fileName) ?: return@withContext false
        try {
            files.mkdirs(dir)
            files.writeText(file, csv)
            removeAllExcept(fileName)
            true
        } catch (e: Exception) {
            AppLog.w(TAG, "pending csv not written", e)
            files.delete(file)
            false
        }
    }

    override suspend fun read(fileName: String): String? = withContext(io) {
        val file = fileFor(fileName) ?: return@withContext null
        try {
            if (files.isFile(file)) files.readText(file) else null
        } catch (e: Exception) {
            AppLog.w(TAG, "pending csv not read", e)
            null
        }
    }

    override suspend fun delete(fileName: String) {
        withContext(io) { fileFor(fileName)?.let { files.delete(it) } }
    }

    override suspend fun deleteAllExcept(keep: String?) {
        withContext(io) { removeAllExcept(keep) }
    }

    private fun removeAllExcept(keep: String?) {
        files.list(dir).filter { it != keep }.forEach { files.delete(childPath(dir, it)) }
    }

    private fun fileFor(fileName: String): String? =
        childPath(dir, fileName).takeIf { fileName.isNotBlank() && fileName.substringAfterLast('/') == fileName && fileName != "." && fileName != ".." }

    private companion object {
        const val TAG = "PendingExportFileStore"
        const val DIR_NAME = "pending-save"
    }
}
