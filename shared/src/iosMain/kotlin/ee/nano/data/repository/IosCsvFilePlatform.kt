package ee.nano.data.repository

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.io.RawSink
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL

@OptIn(ExperimentalForeignApi::class)
class IosCsvFilePlatform : CsvFilePlatform {

    private val manager: NSFileManager get() = NSFileManager.defaultManager

    override fun shareUriFor(path: String): String = NSURL.fileURLWithPath(path).absoluteString ?: path

    override fun openDocument(documentUri: String): RawSink? {
        val path = filePath(documentUri) ?: return null
        val folder = path.substringBeforeLast('/')
        if (!manager.fileExistsAtPath(folder)) {
            manager.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
        }
        return SystemFileSystem.sink(Path(path))
    }

    override fun deleteDocument(documentUri: String): Boolean {
        val path = filePath(documentUri) ?: return false
        return manager.removeItemAtPath(path, error = null)
    }

    private fun filePath(documentUri: String): String? =
        NSURL.URLWithString(documentUri)?.takeIf { it.isFileURL() }?.path?.takeIf { it.contains('/') }
}
