package ee.nano.testsupport

import ee.nano.domain.repository.IPendingExportFileStore

internal class FakePendingExportFileStore(var failWrites: Boolean = false) : IPendingExportFileStore {

    val files: MutableMap<String, String> = mutableMapOf()

    override suspend fun write(fileName: String, csv: String): Boolean {
        if (failWrites) return false
        files[fileName] = csv
        files.keys.retainAll(setOf(fileName))
        return true
    }

    override suspend fun read(fileName: String): String? = files[fileName]

    override suspend fun delete(fileName: String) {
        files.remove(fileName)
    }

    override suspend fun deleteAllExcept(keep: String?) {
        files.keys.retainAll(setOfNotNull(keep))
    }
}
