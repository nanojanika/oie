package ee.nano.data.repository

import kotlinx.io.RawSink
import kotlinx.io.asSink
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream

class CsvFileWriterImplJvmTest : CsvFileWriterImplScenarios() {

    @get:Rule
    val temp = TemporaryFolder()

    override fun newCacheFileSystem(nowMillis: () -> Long): CacheFileSystem = JvmCacheFileSystem(temp.root)

    override fun setLastModified(path: String, millis: Long) {
        assertTrue("setLastModified($path)", File(temp.root, path).setLastModified(millis))
    }

    override fun readBytes(path: String): ByteArray? = File(temp.root, path).takeIf { it.isFile }?.readBytes()

    override fun newDocuments(): TestDocuments = FileDocuments(temp.newFolder("documents"))

    private class FileDocuments(private val dir: File) : TestDocuments {
        override fun open(name: String): RawSink = FileOutputStream(File(dir, name)).asSink()

        override fun bytes(name: String): ByteArray? = File(dir, name).takeIf { it.exists() }?.readBytes()

        override fun delete(name: String): Boolean = File(dir, name).delete()
    }
}
