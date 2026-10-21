package ee.nano.testsupport

import ee.nano.domain.repository.ICsvFileWriter

internal class FakeCsvFileWriter(
    var failShareWrites: Boolean = false,
    var failDocumentWrites: Boolean = false,
) : ICsvFileWriter {

    val shareFiles: MutableMap<String, String> = mutableMapOf()

    val documents: MutableMap<String, String> = mutableMapOf()
    val deletedDocuments: MutableList<String> = mutableListOf()

    override suspend fun writeShareFile(fileName: String, csv: String): String? {
        if (failShareWrites) return null
        shareFiles[fileName] = csv
        return "content://test.fileprovider/pollen_exports/$fileName"
    }

    var oldShareSweeps = 0

    override suspend fun deleteOldShareFiles() {
        oldShareSweeps++
    }

    override suspend fun writeDocument(documentUri: String, csv: String): Boolean {
        if (failDocumentWrites) return false
        documents[documentUri] = csv
        return true
    }

    override suspend fun deleteDocument(documentUri: String): Boolean {
        deletedDocuments += documentUri
        documents.remove(documentUri)
        return true
    }
}
