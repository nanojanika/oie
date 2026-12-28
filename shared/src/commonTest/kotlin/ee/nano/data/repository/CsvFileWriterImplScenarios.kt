package ee.nano.data.repository

import ee.nano.domain.model.DateRange
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.testsupport.recordingAppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSink
import kotlinx.io.readByteArray
import kotlin.coroutines.CoroutineContext
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

abstract class CsvFileWriterImplScenarios {

    protected lateinit var files: CacheFileSystem

    protected abstract fun newCacheFileSystem(nowMillis: () -> Long): CacheFileSystem

    protected abstract fun setLastModified(path: String, millis: Long)

    protected abstract fun readBytes(path: String): ByteArray?

    protected abstract fun newDocuments(): TestDocuments

    interface TestDocuments {
        fun open(name: String): RawSink

        fun bytes(name: String): ByteArray?

        fun delete(name: String): Boolean
    }

    class InMemoryDocuments : TestDocuments {
        private val documents = mutableMapOf<String, ByteArray>()

        override fun open(name: String): RawSink {
            documents[name] = ByteArray(0)
            return object : RawSink {
                override fun write(source: Buffer, byteCount: Long) {
                    documents[name] = documents.getValue(name) + source.readByteArray(byteCount.toInt())
                }

                override fun flush() {}

                override fun close() {}
            }
        }

        override fun bytes(name: String): ByteArray? = documents[name]

        override fun delete(name: String): Boolean = documents.remove(name) != null
    }

    private val io = StandardTestDispatcher()

    private lateinit var documents: TestDocuments

    private inner class TempDirPlatform : CsvFilePlatform {
        var failWith: Exception? = null
        var noStream = false

        val sharedFiles = mutableListOf<String>()

        override fun shareUriFor(path: String): String {
            sharedFiles += path
            return "content://test.fileprovider/pollen_exports/${path.name()}"
        }

        override fun openDocument(documentUri: String): RawSink? {
            failWith?.let { throw it }
            return if (noStream) null else documents.open(documentUri.substringAfterLast('/'))
        }

        override fun deleteDocument(documentUri: String): Boolean {
            failWith?.let { throw it }
            return documents.delete(documentUri.substringAfterLast('/'))
        }
    }

    private lateinit var platform: TempDirPlatform
    private var now = 10 * CsvFileWriterImpl.SHARE_KEEP_MS
    private lateinit var writer: CsvFileWriterImpl

    private val csv = "Kuupäev;Lepp\n01.06.2026;12\n"

    private val shareDir = CsvFileWriterImpl.SHARE_DIR

    private val shareRoot: String get() = files.absolutePath(shareDir)

    @BeforeTest
    fun setUpWriter() {
        files = newCacheFileSystem { now }
        documents = newDocuments()
        platform = TempDirPlatform()
        writer = CsvFileWriterImpl(files, platform, io) { now }
    }

    @Test
    fun `a share file is written as utf-8 bytes in a folder of its own under share and its content uri returned`() = runTest(io) {
        val uri = writer.writeShareFile("pollen-export-ann.csv", csv)

        val file = platform.sharedFiles.single()
        assertEquals("pollen-export-ann.csv", file.name())
        assertEquals(shareRoot, file.folder().folder())
        assertEquals("content://test.fileprovider/pollen_exports/pollen-export-ann.csv", uri)
        assertContentEquals(csv.encodeToByteArray(), readBytes(file.relative()))
    }

    @Test
    fun `a share file is written under a tmp name and renamed before its uri is handed out`() = runTest(io) {
        val seen = mutableListOf<List<String>>()
        val listing = object : CsvFilePlatform by platform {
            override fun shareUriFor(path: String): String {
                seen += files.list(path.folder().relative()).sorted()
                return platform.shareUriFor(path)
            }
        }

        CsvFileWriterImpl(files, listing, io) { now }.writeShareFile("a.csv", csv)

        assertEquals(listOf(listOf("a.csv")), seen)
    }

    @Test
    fun `a share is written only under its tmp name so a partial file in the way fails it before the final name exists`() = runTest(io) {
        val fixed = CsvFileWriterImpl(files, platform, io, newShareFolderName = { "fixed" }) { now }
        files.mkdirs("$shareDir/fixed/a.csv${CsvFileWriterImpl.PARTIAL_SUFFIX}")

        assertNull(fixed.writeShareFile("a.csv", csv))
        assertFalse(files.exists("$shareDir/fixed"))
        assertTrue(platform.sharedFiles.isEmpty())
    }

    @Test
    fun `a share whose final name is taken fails the rename and hands out nothing`() = runTest(io) {
        val fixed = CsvFileWriterImpl(files, platform, io, newShareFolderName = { "fixed" }) { now }
        files.mkdirs("$shareDir/fixed/a.csv/inside")

        assertNull(fixed.writeShareFile("a.csv", csv))
        assertTrue(platform.sharedFiles.isEmpty())
    }

    @Test
    fun `a second share of the same name leaves the first file as it was`() = runTest(io) {
        writer.writeShareFile("a.csv", "first\n")
        writer.writeShareFile("a.csv", "second\n")

        val (first, second) = platform.sharedFiles
        assertEquals("first\n", files.readText(first.relative()))
        assertEquals("second\n", files.readText(second.relative()))
    }

    @Test
    fun `a share sweeps shares past the keep time and the cache-root csvs of older builds`() = runTest(io) {
        writer.writeShareFile("old.csv", csv)
        val old = platform.sharedFiles.single().folder().relative()
        setLastModified(old, now - CsvFileWriterImpl.SHARE_KEEP_MS - 1)
        writer.writeShareFile("recent.csv", csv)
        val recent = platform.sharedFiles.last().folder().relative()
        val legacy = "pollen-export-legacy.csv".also { files.writeText(it, "legacy") }
        val pending = "pending-save/pending-1.csv".also { files.writeText(it, "pending") }

        writer.writeShareFile("new.csv", csv)

        assertFalse(files.exists(old))
        assertTrue(files.exists(recent))
        assertFalse(files.exists(legacy))
        assertTrue(files.exists(pending), "the pending save is not a share")

        files.mkdirs(old)
        setLastModified(old, now - CsvFileWriterImpl.SHARE_KEEP_MS - 1)
        writer.deleteOldShareFiles()
        assertFalse(files.exists(old))
        assertTrue(files.exists(recent))
    }

    @Test
    fun `an unsafe share name writes nothing and is logged`() = runTest(io) {
        recordingAppLog { lines ->
            val names = listOf("", " ", ".", "..", "../escape.csv", "sub/a.csv")
            for (name in names) {
                assertNull(writer.writeShareFile(name, csv), name)
            }
            assertFalse(files.exists("../escape.csv"))
            assertTrue(platform.sharedFiles.isEmpty())
            assertEquals(names.size, lines.count { it.message == "share csv name not a plain file name" })
        }
    }

    @Test
    fun `a long name is cut below the file-name limit keeping the extension and whole characters`() = runTest(io) {
        val name = "pollen-export-" + "Õ🌼".repeat(100) + ".csv"

        assertTrue(writer.writeShareFile(name, csv) != null)

        val written = platform.sharedFiles.single().name()
        assertTrue(written.endsWith(".csv"))
        assertTrue(written.encodeToByteArray().size <= CsvFileWriterImpl.MAX_NAME_BYTES)
        assertTrue(name.startsWith(written.removeSuffix(".csv")))
        assertFalse(written.removeSuffix(".csv").last().isHighSurrogate())
    }

    @Test
    fun `the name suggested for a 300-character nickname is shared as previewed`() = runTest(io) {
        val previewed = ExportCsvUseCase.suggestFileName(DateRange.of("2026-06-01", "2026-06-07"), listOf("Mõmmi".repeat(60)))

        assertTrue(writer.writeShareFile(previewed, csv) != null)

        assertTrue(previewed.encodeToByteArray().size <= CsvFileWriterImpl.MAX_NAME_BYTES)
        assertEquals(previewed, platform.sharedFiles.single().name())
    }

    @Test
    fun `a share file that cannot be written reports null and leaves no folder and logs it`() = runTest(io) {
        recordingAppLog { lines ->
            files.writeText(shareDir, "not a folder")

            assertNull(writer.writeShareFile("a.csv", csv))
            assertTrue(lines.any { it.message == "share csv not written" && it.error is IOException })
            assertTrue(files.isFile(shareDir))
        }
    }

    @Test
    fun `a picked document gets the same bytes`() = runTest(io) {
        assertTrue(writer.writeDocument("content://docs/document/42", csv))

        assertContentEquals(csv.encodeToByteArray(), documents.bytes("42"))
    }

    @Test
    fun `a provider that gives no stream or throws reports not written and logs it`() = runTest(io) {
        recordingAppLog { lines ->
            platform.noStream = true
            assertFalse(writer.writeDocument("content://docs/document/42", csv))

            platform.noStream = false
            platform.failWith = IllegalStateException("revoked")
            assertFalse(writer.writeDocument("content://docs/document/42", csv))

            assertEquals(2, lines.count { it.message == "picked document not written" })
        }
    }

    @Test
    fun `a picked document is deleted best effort and a refused delete is logged`() = runTest(io) {
        recordingAppLog { lines ->
            writer.writeDocument("content://docs/document/42", csv)

            assertTrue(writer.deleteDocument("content://docs/document/42"))
            assertNull(documents.bytes("42"))

            assertFalse(writer.deleteDocument("content://docs/document/42"))
            platform.failWith = UnsupportedOperationException("no delete")
            assertFalse(writer.deleteDocument("content://docs/document/42"))
            assertEquals(2, lines.count { it.message == "picked document not deleted" })
        }
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a caller cancelled while waiting for the io dispatcher writes nothing and logs nothing`() = runTest(io) {
        recordingAppLog { lines ->
            val held = mutableListOf<Runnable>()
            val heldIo = object : CoroutineDispatcher() {
                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    held += block
                }
            }
            val waitingWriter = CsvFileWriterImpl(files, platform, heldIo) { now }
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
            assertNull(documents.bytes("42"))
            assertTrue(lines.isEmpty())
        }
    }

    @Test
    fun `cancellation from the provider is rethrown and not reported as a failure`() = runTest(io) {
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
            override fun shareUriFor(path: String): String = throw CancellationException("cancelled")
        }
        val cancelling = CsvFileWriterImpl(files, cancellingPlatform, io) { now }

        try {
            cancelling.writeShareFile("a.csv", csv)
            fail("cancellation swallowed")
        } catch (_: CancellationException) {
        }
        assertEquals(emptyList<String>(), files.list(shareDir))
    }

    private fun String.name(): String = substringAfterLast('/')

    private fun String.folder(): String = substringBeforeLast('/')

    private fun String.relative(): String = removePrefix(files.absolutePath(CacheFileSystem.ROOT) + "/")
}
