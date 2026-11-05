package ee.nano.data.repository

import ee.nano.util.iosShareRootPath
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.io.RawSink
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.posix.rmdir

@OptIn(ExperimentalForeignApi::class)
class IosCsvFilePlatform(private val shareRoot: String = iosShareRootPath()) : CsvFilePlatform {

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
        val deleted = !manager.fileExistsAtPath(path) || manager.removeItemAtPath(path, error = null)
        if (deleted) removeEmptyShareFolder(path.substringBeforeLast('/'))
        return deleted
    }

    private fun removeEmptyShareFolder(folder: String) {
        if (folder.substringBeforeLast('/') != shareRoot) return
        rmdir(folder)
    }

    private fun filePath(documentUri: String): String? =
        NSURL.URLWithString(documentUri)?.takeIf { it.isFileURL() }?.path?.takeIf { it.contains('/') }
}
