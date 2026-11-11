package ee.nano.data.repository

import ee.nano.testsupport.ExpectedExports
import ee.nano.util.iosShareRootPath
import ee.nano.util.temporaryDirectoryPath
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class)
class IosCsvExportGoldenFileTest {

    private val root = NSTemporaryDirectory().trimEnd('/') + "/ee.nano.test.csv-golden-" + NSUUID().UUIDString
    private val io = StandardTestDispatcher()
    private val platform = IosCsvFilePlatform()
    private val writer = CsvFileWriterImpl(IosCacheFileSystem(root), platform, io)

    private val goldenFiles = listOf(
        "analysis_export_self_child_dependent.csv",
        "pollen_baseline_full_et.csv",
        "pollen_baseline_multi.csv",
        "pollen_baseline_single.csv",
    )

    @AfterTest
    fun removeRoot() {
        NSFileManager.defaultManager.removeItemAtPath(root, error = null)
    }

    @Test
    fun `a share file is the golden bytes at a file url with the export's name under share`() = runTest(io) {
        for (name in goldenFiles) {
            val exportName = "pollen-export-🦊 Ann-2026-06-01-2026-06-07.csv"
            val uri = assertNotNull(writer.writeShareFile(exportName, ExpectedExports.text(name)), name)

            val path = assertNotNull(filePath(uri), uri)
            assertEquals(exportName, path.substringAfterLast('/'))
            assertEquals("$root/${CsvFileWriterImpl.SHARE_DIR}", path.substringBeforeLast('/').substringBeforeLast('/'))
            assertContentEquals(ExpectedExports.text(name).encodeToByteArray(), bytes(path), name)
        }
    }

    @Test
    fun `a save written into its staged file url is the golden bytes and replaces a longer file`() = runTest(io) {
        val staged = NSURL.fileURLWithPath("$root/${CsvFileWriterImpl.SHARE_DIR}/save-folder/pollen-export-Kai.csv").absoluteString
        val uri = assertNotNull(staged)
        assertTrue(writer.writeDocument(uri, ExpectedExports.text("analysis_export_self_child_dependent.csv")))

        for (name in goldenFiles) {
            assertTrue(writer.writeDocument(uri, ExpectedExports.text(name)), name)
            assertContentEquals(ExpectedExports.text(name).encodeToByteArray(), bytes(assertNotNull(filePath(uri))), name)
        }
        assertTrue(writer.deleteDocument(uri))
        assertNull(bytes(assertNotNull(filePath(uri))))
    }

    @Test
    fun `a deleted save takes its own empty folder with it and only that folder`() = runTest(io) {
        val shareRoot = "$root/${CsvFileWriterImpl.SHARE_DIR}"
        val staging = IosCsvFilePlatform(shareRoot)
        val alone = assertNotNull(NSURL.fileURLWithPath("$shareRoot/save-a/pollen-export-Kai.csv").absoluteString)
        val shared = assertNotNull(NSURL.fileURLWithPath("$shareRoot/save-b/pollen-export-Kai.csv").absoluteString)
        val outside = assertNotNull(NSURL.fileURLWithPath("$root/elsewhere/pollen-export-Kai.csv").absoluteString)
        val csv = ExpectedExports.text("pollen_baseline_single.csv")
        val writing = CsvFileWriterImpl(IosCacheFileSystem(root), staging, io)
        for (uri in listOf(alone, shared, outside)) assertTrue(writing.writeDocument(uri, csv), uri)
        assertTrue(writing.writeDocument(assertNotNull(NSURL.fileURLWithPath("$shareRoot/save-b/other.csv").absoluteString), csv))

        for (uri in listOf(alone, shared, outside)) assertTrue(staging.deleteDocument(uri), uri)

        val manager = NSFileManager.defaultManager
        assertFalse(manager.fileExistsAtPath("$shareRoot/save-a"), "the save's own folder goes")
        assertTrue(manager.fileExistsAtPath("$shareRoot/save-b/other.csv"), "a folder that still holds a file stays")
        assertTrue(manager.fileExistsAtPath("$root/elsewhere"), "a folder outside the share folder stays")
        assertTrue(manager.fileExistsAtPath(shareRoot), "the share folder itself stays")
        assertTrue(staging.deleteDocument(alone), "a file already gone counts as deleted")
    }

    @Test
    fun `a uri that is not a file url has no output and is not deleted`() = runTest(io) {
        assertNull(platform.openDocument("content://docs/document/42"))
        assertFalse(platform.deleteDocument("content://docs/document/42"))
        assertFalse(writer.writeDocument("content://docs/document/42", ExpectedExports.text("pollen_baseline_single.csv")))
    }

    @Test
    fun `the export sheet stages saves in the share folder the writer sweeps`() {
        assertEquals(NSTemporaryDirectory().trimEnd('/'), temporaryDirectoryPath())
        assertEquals("${temporaryDirectoryPath()}/${CsvFileWriterImpl.SHARE_DIR}", iosShareRootPath())
    }

    private fun filePath(uri: String): String? = NSURL.URLWithString(uri)?.takeIf { it.isFileURL() }?.path

    private fun bytes(path: String): ByteArray? {
        val file = Path(path)
        if (SystemFileSystem.metadataOrNull(file)?.isRegularFile != true) return null
        return SystemFileSystem.source(file).buffered().use { it.readByteArray() }
    }
}
