package ee.nano.data.repository

import kotlinx.io.RawSink
import platform.Foundation.NSURL

class IosCsvFilePlatform : CsvFilePlatform {

    override fun shareUriFor(path: String): String = NSURL.fileURLWithPath(path).absoluteString ?: path

    override fun openDocument(documentUri: String): RawSink? = null

    override fun deleteDocument(documentUri: String): Boolean = false
}
