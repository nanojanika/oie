package ee.nano.data.repository

import ee.nano.domain.model.DateRange
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.testsupport.recordingAppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.coroutines.CoroutineContext
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

class CsvFileWriterImplTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val cacheDir: File get() = temp.root
    private val documentsDir: File by lazy { temp.newFolder("documents") }

    private val io = StandardTestDispatcher()

    private inner class TempDirPlatform : CsvFilePlatform {
        var failWith: Exception? = null
        var noStream = false
        val sharedFiles = mutableListOf<File>()

        override fun shareUriFor(file: File): String {
            sharedFiles += file
            return "content://test.fileprovider/pollen_exports/${file.name}"
        }

        override fun openDocument(documentUri: String): OutputStream? {
            failWith?.let { throw it }
            return if (noStream) null else FileOutputStream(File(documentsDir, documentUri.substringAfterLast('/')))
        }

        override fun deleteDocument(documentUri: String): Boolean {
            failWith?.let { throw it }
            return File(documentsDir, documentUri.substringAfterLast('/')).delete()
        }
    }

    private val platform = TempDirPlatform()
    private var now = 10 * CsvFileWriterImpl.SHARE_KEEP_MS
    private val writer by lazy { CsvFileWriterImpl(cacheDir, platform, io) { now } }

    private val csv = "Kuupäev;Lepp\n01.06.2026;12\n"

    private val shareRoot: File get() = File(cacheDir, CsvFileWriterImpl.SHARE_DIR)

    @Test
    fun `a share file is written as utf-8 bytes in a folder of its own under share and its content uri returned`() = runTest(io) {
        val uri = writer.writeShareFile("pollen-export-ann.csv", csv)

        val file = platform.sharedFiles.single()
        assertEquals("pollen-export-ann.csv", file.name)
        assertEquals(shareRoot, file.folder().folder())
        assertEquals("content://test.fileprovider/pollen_exports/pollen-export-ann.csv", uri)
        assertArrayEquals(csv.toByteArray(Charsets.UTF_8), file.readBytes())
    }

    @Test
    fun `a share file is written under a tmp name and renamed before its uri is handed out`() = runTest(io) {
        val seen = mutableListOf<List<String>>()
        val listing = object : CsvFilePlatform by platform {
            override fun shareUriFor(file: File): String {
                seen += file.folder().list().orEmpty().sorted()
                return platform.shareUriFor(file)
            }
        }

        CsvFileWriterImpl(cacheDir, listing, io) { now }.writeShareFile("a.csv", csv)

        assertEquals(listOf(listOf("a.csv")), seen)
    }

    @Test
    fun `a share is written only under its tmp name, so a partial file in the way fails it before the final name exists`() = runTest(io) {
        val fixed = CsvFileWriterImpl(cacheDir, platform, io, newShareFolderName = { "fixed" }) { now }
        File(shareRoot, "fixed/a.csv${CsvFileWriterImpl.PARTIAL_SUFFIX}").mkdirs()

        assertNull(fixed.writeShareFile("a.csv", csv))
        assertFalse(File(shareRoot, "fixed").exists())
        assertTrue(platform.sharedFiles.isEmpty())
    }

    @Test
    fun `a share whose final name is taken fails the rename and hands out nothing`() = runTest(io) {
        val fixed = CsvFileWriterImpl(cacheDir, platform, io, newShareFolderName = { "fixed" }) { now }
        File(shareRoot, "fixed/a.csv/inside").mkdirs()

        assertNull(fixed.writeShareFile("a.csv", csv))
        assertTrue(platform.sharedFiles.isEmpty())
    }

    @Test
    fun `a second share of the same name leaves the first file as it was`() = runTest(io) {
        writer.writeShareFile("a.csv", "first\n")
        writer.writeShareFile("a.csv", "second\n")

        val (first, second) = platform.sharedFiles
        assertEquals("first\n", first.readText())
        assertEquals("second\n", second.readText())
    }

    @Test
    fun `a share sweeps shares past the keep time and the cache-root csvs of older builds`() = runTest(io) {
        writer.writeShareFile("old.csv", csv)
        val old = platform.sharedFiles.single().folder()
        old.setLastModified(now - CsvFileWriterImpl.SHARE_KEEP_MS - 1)
        writer.writeShareFile("recent.csv", csv)
        val recent = platform.sharedFiles.last().folder()
        val legacy = File(cacheDir, "pollen-export-legacy.csv").apply { writeText("legacy") }
        val pending = File(cacheDir, "pending-save/pending-1.csv").apply { folder().mkdirs(); writeText("pending") }

        writer.writeShareFile("new.csv", csv)

        assertFalse(old.exists())
        assertTrue(recent.exists())
        assertFalse(legacy.exists())
        assertTrue("the pending save is not a share", pending.exists())

        old.mkdirs()
        old.setLastModified(now - CsvFileWriterImpl.SHARE_KEEP_MS - 1)
        writer.deleteOldShareFiles()
        assertFalse(old.exists())
        assertTrue(recent.exists())
    }

    @Test
    fun `an unsafe share name writes nothing and is logged`() = runTest(io) { recordingAppLog { lines ->
        val names = listOf("", " ", ".", "..", "../escape.csv", "sub/a.csv")
        for (name in names) {
            assertNull(name, writer.writeShareFile(name, csv))
        }
        assertFalse(File(cacheDir.parentFile, "escape.csv").exists())
        assertTrue(platform.sharedFiles.isEmpty())
        assertEquals(names.size, lines.count { it.message == "share csv name not a plain file name" })
    } }

    @Test
    fun `a long name is cut below the file-name limit keeping the extension and whole characters`() = runTest(io) {
        val name = "pollen-export-" + "Õ🌼".repeat(100) + ".csv"

        assertTrue(writer.writeShareFile(name, csv) != null)

        val written = platform.sharedFiles.single().name
        assertTrue(written.endsWith(".csv"))
        assertTrue(written.toByteArray(Charsets.UTF_8).size <= CsvFileWriterImpl.MAX_NAME_BYTES)
        assertTrue(name.startsWith(written.removeSuffix(".csv")))
        assertFalse(Character.isHighSurrogate(written.removeSuffix(".csv").last()))
    }

    @Test
    fun `the name suggested for a 300-character nickname is shared as previewed`() = runTest(io) {
        val previewed = ExportCsvUseCase.suggestFileName(DateRange.of("2026-06-01", "2026-06-07"), listOf("Mõmmi".repeat(60)))

        assertTrue(writer.writeShareFile(previewed, csv) != null)

        assertTrue(previewed.toByteArray(Charsets.UTF_8).size <= CsvFileWriterImpl.MAX_NAME_BYTES)
        assertEquals(previewed, platform.sharedFiles.single().name)
    }

    @Test
    fun `a share file that cannot be written reports null, leaves no folder and logs it`() = runTest(io) { recordingAppLog { lines ->
        shareRoot.writeText("not a folder")

        assertNull(writer.writeShareFile("a.csv", csv))
        assertTrue(lines.any { it.message == "share csv not written" && it.error is IOException })
        assertTrue(shareRoot.isFile)
    } }

    @Test
    fun `a picked document gets the same bytes`() = runTest(io) {
        assertTrue(writer.writeDocument("content://docs/document/42", csv))

        assertArrayEquals(csv.toByteArray(Charsets.UTF_8), File(documentsDir, "42").readBytes())
    }

    @Test
    fun `a provider that gives no stream or throws reports not written and logs it`() = runTest(io) { recordingAppLog { lines ->
        platform.noStream = true
        assertFalse(writer.writeDocument("content://docs/document/42", csv))

        platform.noStream = false
        platform.failWith = SecurityException("revoked")
        assertFalse(writer.writeDocument("content://docs/document/42", csv))

        assertEquals(2, lines.count { it.message == "picked document not written" })
    } }

    @Test
    fun `a picked document is deleted best effort and a refused delete is logged`() = runTest(io) { recordingAppLog { lines ->
        writer.writeDocument("content://docs/document/42", csv)

        assertTrue(writer.deleteDocument("content://docs/document/42"))
        assertFalse(File(documentsDir, "42").exists())

        assertFalse(writer.deleteDocument("content://docs/document/42"))
        platform.failWith = UnsupportedOperationException("no delete")
        assertFalse(writer.deleteDocument("content://docs/document/42"))
        assertEquals(2, lines.count { it.message == "picked document not deleted" })
    } }

    @Test
    fun `a caller cancelled while waiting for the io dispatcher writes nothing and logs nothing`() = runTest(io) { recordingAppLog { lines ->
        val held = mutableListOf<Runnable>()
        val heldIo = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                held += block
            }
        }
        val waitingWriter = CsvFileWriterImpl(cacheDir, platform, heldIo) { now }
        val share = launch { waitingWriter.writeShareFile("a.csv", csv) }
        val document = launch { waitingWriter.writeDocument("content://docs/document/42", csv) }
        runCurrent()
        assertEquals(2, held.size)
        share.cancel()
        document.cancel()
        held.forEach { it.run() }
        advanceUntilIdle()

        assertTrue(share.isCancelled && document.isCancelled)
        assertTrue(platform.sharedFiles.isEmpty())
        assertFalse(File(documentsDir, "42").exists())
        assertTrue(lines.isEmpty())
    } }

    @Test
    fun `cancellation from the provider is rethrown, not reported as a failure`() = runTest(io) {
        platform.failWith = CancellationException("cancelled")

        try {
            writer.writeDocument("content://docs/document/42", csv)
            fail("cancellation swallowed")
        } catch (_: CancellationException) {
        }
        try {
            writer.deleteDocument("content://docs/document/42")
            fail("cancellation swallowed")
        } catch (_: CancellationException) {
        }
    }

    @Test
    fun `cancellation while sharing is rethrown and leaves no share folder`() = runTest(io) {
        val cancellingPlatform = object : CsvFilePlatform by platform {
            override fun shareUriFor(file: File): String = throw CancellationException("cancelled")
        }
        val cancelling = CsvFileWriterImpl(cacheDir, cancellingPlatform, io) { now }

        try {
            cancelling.writeShareFile("a.csv", csv)
            fail("cancellation swallowed")
        } catch (_: CancellationException) {
        }
        assertEquals(emptyList<File>(), shareRoot.listFiles()?.toList().orEmpty())
    }

    private fun File.folder(): File = checkNotNull(parentFile)
}
