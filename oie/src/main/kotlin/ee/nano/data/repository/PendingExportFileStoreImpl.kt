package ee.nano.data.repository

import ee.nano.domain.repository.IPendingExportFileStore
import ee.nano.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class PendingExportFileStoreImpl(cacheDir: File) : IPendingExportFileStore {

    private val dir = File(cacheDir, DIR_NAME)

    override suspend fun write(fileName: String, csv: String): Boolean = withContext(Dispatchers.IO) {
        val file = fileFor(fileName) ?: return@withContext false
        try {
            dir.mkdirs()
            file.writeText(csv, Charsets.UTF_8)
            removeAllExcept(fileName)
            true
        } catch (e: Exception) {
            AppLog.w(TAG, "pending csv not written", e)
            file.delete()
            false
        }
    }

    override suspend fun read(fileName: String): String? = withContext(Dispatchers.IO) {
        val file = fileFor(fileName) ?: return@withContext null
        try {
            if (file.isFile) file.readText(Charsets.UTF_8) else null
        } catch (e: Exception) {
            AppLog.w(TAG, "pending csv not read", e)
            null
        }
    }

    override suspend fun delete(fileName: String) {
        withContext(Dispatchers.IO) { fileFor(fileName)?.delete() }
    }

    override suspend fun deleteAllExcept(keep: String?) {
        withContext(Dispatchers.IO) { removeAllExcept(keep) }
    }

    private fun removeAllExcept(keep: String?) {
        dir.listFiles()?.filter { it.name != keep }?.forEach { it.delete() }
    }

    private fun fileFor(fileName: String): File? =
        File(dir, fileName).takeIf { fileName.isNotBlank() && it.name == fileName && fileName != "." && fileName != ".." }

    private companion object {
        const val TAG = "PendingExportFileStore"
        const val DIR_NAME = "pending-save"
    }
}
