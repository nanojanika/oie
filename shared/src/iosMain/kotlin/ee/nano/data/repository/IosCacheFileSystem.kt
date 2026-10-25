package ee.nano.data.repository

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.BooleanVar
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.io.IOException
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosCacheFileSystem(private val root: String) : CacheFileSystem {

    private val manager: NSFileManager get() = NSFileManager.defaultManager

    private fun file(path: String): String = if (path == CacheFileSystem.ROOT) root else "$root/$path"

    override fun exists(path: String): Boolean = manager.fileExistsAtPath(file(path))

    override fun isDirectory(path: String): Boolean = memScoped {
        val isDirectory = alloc<BooleanVar>()
        manager.fileExistsAtPath(file(path), isDirectory.ptr) && isDirectory.value
    }

    override fun mkdirs(path: String): Boolean {
        if (isDirectory(path)) return false
        return manager.createDirectoryAtPath(file(path), withIntermediateDirectories = true, attributes = null, error = null)
    }

    override fun list(dir: String): List<String> =
        manager.contentsOfDirectoryAtPath(file(dir), error = null)?.map { it as String }.orEmpty()

    override fun writeText(path: String, text: String) {
        val parent = path.substringBeforeLast('/', CacheFileSystem.ROOT)
        if (!isDirectory(parent)) mkdirs(parent)
        val bytes = text.encodeToByteArray()
        val data = if (bytes.isEmpty()) NSData() else bytes.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
        }
        if (!data.writeToFile(file(path), atomically = false)) throw IOException("cannot write $path")
    }

    override fun readText(path: String): String {
        val data = NSData.dataWithContentsOfFile(file(path)) ?: throw IOException("cannot read $path")
        val length = data.length.toInt()
        if (length == 0) return ""
        val bytes = data.bytes ?: throw IOException("cannot read $path")
        return bytes.reinterpret<ByteVar>().readBytes(length).decodeToString()
    }

    override fun rename(from: String, to: String): Boolean = platform.posix.rename(file(from), file(to)) == 0

    override fun delete(path: String): Boolean = platform.posix.remove(file(path)) == 0

    override fun deleteRecursively(path: String): Boolean =
        !exists(path) || manager.removeItemAtPath(file(path), error = null)

    override fun lastModifiedMillis(path: String): Long? {
        val attributes = manager.attributesOfItemAtPath(file(path), error = null) ?: return null
        val date = attributes[NSFileModificationDate] as? NSDate ?: return null
        return (date.timeIntervalSince1970 * 1000).toLong()
    }

    override fun absolutePath(path: String): String = file(path)
}
