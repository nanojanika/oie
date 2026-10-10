package ee.nano.domain.repository

interface ICsvFileWriter {
    suspend fun writeShareFile(fileName: String, csv: String): String?

    suspend fun deleteOldShareFiles()

    suspend fun writeDocument(documentUri: String, csv: String): Boolean

    suspend fun deleteDocument(documentUri: String): Boolean
}
