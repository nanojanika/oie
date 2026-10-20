package ee.nano.domain.repository

interface IPendingExportFileStore {
    suspend fun write(fileName: String, csv: String): Boolean

    suspend fun read(fileName: String): String?

    suspend fun delete(fileName: String)

    suspend fun deleteAllExcept(keep: String?)
}
