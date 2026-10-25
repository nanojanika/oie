package ee.nano.data.repository

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.dateWithTimeIntervalSince1970
import kotlin.test.AfterTest
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class)
class IosCsvFileWriterImplTest : CsvFileWriterImplScenarios() {

    private val root = NSTemporaryDirectory().trimEnd('/') + "/ee.nano.test.csv-writer-" + NSUUID().UUIDString

    override fun newCacheFileSystem(nowMillis: () -> Long): CacheFileSystem {
        NSFileManager.defaultManager.createDirectoryAtPath(root, withIntermediateDirectories = true, attributes = null, error = null)
        return IosCacheFileSystem(root)
    }

    override fun setLastModified(path: String, millis: Long) {
        val date = NSDate.dateWithTimeIntervalSince1970(millis / 1000.0)
        assertTrue(
            NSFileManager.defaultManager.setAttributes(mapOf(NSFileModificationDate to date), ofItemAtPath = "$root/$path", error = null),
            "setLastModified($path)"
        )
    }

    override fun readBytes(path: String): ByteArray? {
        val file = Path("$root/$path")
        if (SystemFileSystem.metadataOrNull(file)?.isRegularFile != true) return null
        return SystemFileSystem.source(file).buffered().use { it.readByteArray() }
    }

    override fun newDocuments(): TestDocuments = InMemoryDocuments()

    @AfterTest
    fun removeRoot() {
        NSFileManager.defaultManager.removeItemAtPath(root, error = null)
    }
}
