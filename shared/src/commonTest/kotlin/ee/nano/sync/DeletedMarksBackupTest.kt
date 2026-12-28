package ee.nano.sync

import ee.nano.data.local.NoBackupDirectory
import ee.nano.testsupport.AppLogRecorder
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeletedMarksBackupTest {

    private val logs = AppLogRecorder()
    private val root = Path(SystemTemporaryDirectory, "backup-${Random.nextLong().toULong()}")
    private val dir = Path(root, DeletedMarksBackup.DIR_NAME)
    private val backup get() = DeletedMarksBackup(NoBackupDirectory(root.toString()))

    @BeforeTest
    fun setUp() {
        logs.start()
        SystemFileSystem.createDirectories(root)
    }

    @AfterTest
    fun tearDown() {
        deleteTree(root)
        logs.stop()
    }

    @Test
    fun `every value a mark holds comes back with its type`() {
        val data = mapOf<String, Any?>(
            "text" to "Pea valutab",
            "flag" to true,
            "count" to 7L,
            "small" to 3,
            "dose" to 0.1,
            "nan" to Double.NaN,
            "updatedAt" to KeptTimestamp(1_761_000_000L, 123_456_789),
            "none" to null,
            "symptoms" to listOf(1L, "x", null, mapOf("id" to 2L)),
            "nested" to mapOf("a" to listOf(KeptTimestamp(1L, 0))),
            "place" to KeptGeoPoint(59.43, 24.75),
            "bytes" to KeptBlob(byteArrayOf(1, -2, 127)),
        )
        backup.save("uid", mapOf("marks/uid/diaryEntries/1" to data))

        val (_, batch) = backup.pending().single()

        assertEquals("uid", batch.uid)
        val read = batch.docs.getValue("marks/uid/diaryEntries/1")
        assertEquals(data - "small" - "nan", read - "small" - "nan")
        assertEquals(3L, read["small"], "an Int is kept as Firestore's Long")
        assertTrue((read["nan"] as Double).isNaN())
    }

    @Test
    fun `each batch is its own file - read oldest first - and nothing is left half written`() {
        backup.save("uid", mapOf("marks/uid/symptomMarks/1" to mapOf("i" to 1L)))
        backup.save("uid", mapOf("marks/uid/symptomMarks/2" to mapOf("i" to 2L)))
        backup.save("uid", emptyMap())

        assertEquals(listOf("1", "2"), SystemFileSystem.list(dir).map { it.name.substringBefore('-') }.sorted())
        assertEquals(listOf(setOf("marks/uid/symptomMarks/1"), setOf("marks/uid/symptomMarks/2")), backup.pending().map { it.second.docs.keys })
    }

    @Test
    fun `written-back documents leave their batch - an emptied batch goes - and clear removes them all`() {
        backup.save("uid", mapOf("marks/uid/symptomMarks/1" to emptyMap(), "marks/uid/symptomMarks/2" to emptyMap()))
        backup.save("uid", mapOf("marks/uid/symptomMarks/3" to emptyMap()))

        val (first, second) = backup.pending().map { it.first }
        backup.remove(first, setOf("marks/uid/symptomMarks/1", "marks/uid/symptomMarks/3"))
        assertEquals(
            listOf(setOf("marks/uid/symptomMarks/2"), setOf("marks/uid/symptomMarks/3")),
            backup.pending().map {
                it.second.docs.keys
            },
            "only from the file named"
        )
        backup.remove(second, setOf("marks/uid/symptomMarks/3"))
        assertEquals(listOf(setOf("marks/uid/symptomMarks/2")), backup.pending().map { it.second.docs.keys })
        assertTrue(backup.has(first))
        assertTrue(!backup.has(second), "an emptied batch goes")

        writeText(Path(dir, "9.json.tmp"), "left by a process death")
        assertTrue(backup.clear())
        assertTrue(SystemFileSystem.list(dir).isEmpty(), "the temporary file goes too")
        assertTrue(backup.pending().isEmpty())
    }

    @Test
    fun `a document holding a value marks never hold is left out - and a directory that cannot be made fails the save`() {
        backup.save("uid", mapOf("marks/uid/symptomMarks/1" to mapOf("x" to Any()), "marks/uid/symptomMarks/2" to mapOf("i" to 2L)))
        assertEquals(listOf(setOf("marks/uid/symptomMarks/2")), backup.pending().map { it.second.docs.keys })
        assertEquals(1, logs.count("DeletedMarksBackup") { it.startsWith("A deleted record holds a value") })
        assertTrue(backup.clear())
        SystemFileSystem.delete(dir)

        writeText(dir, "a file in the way")
        val blocked = runCatching { backup.save("uid", mapOf("marks/uid/symptomMarks/1" to emptyMap())) }.exceptionOrNull()
        assertTrue(blocked is IOException, "$blocked")
    }

    @Test
    fun `an unparsable batch is logged and removed`() {
        SystemFileSystem.createDirectories(dir)
        writeText(Path(dir, "1.json"), "{\"uid\":\"uid\"}")
        writeText(Path(dir, "2.json"), "not json")
        backup.save("uid", mapOf("marks/uid/symptomMarks/3" to emptyMap()))

        assertEquals(listOf("uid"), backup.pending().map { it.second.uid })
        val left = SystemFileSystem.list(dir).single()
        assertTrue(left.name.startsWith("3-"))
        assertEquals(2, logs.count("DeletedMarksBackup") { it.startsWith("A deleted records file could not be read; removed") })
    }

    @Test
    fun `a value out of its type or Firestore's range is a damaged file - removed - never a crash at each start`() {
        SystemFileSystem.createDirectories(dir)
        listOf(
            """{"uid":"uid","docs":{"marks/uid/symptomMarks/1":{"f":{"b":"maybe"}}}}""",
            """{"uid":"uid","docs":{"marks/uid/symptomMarks/1":{"f":{"t":[1,1000000000]}}}}""",
            """{"uid":"uid","docs":{"marks/uid/symptomMarks/1":{"f":{"t":[999999999999,0]}}}}""",
            """{"uid":"uid","docs":{"marks/uid/symptomMarks/1":{"f":{"g":["NaN","0.0"]}}}}""",
            """{"uid":"uid","docs":{"marks/uid/symptomMarks/1":{"f":{"g":["91.0","0.0"]}}}}""",
        ).forEachIndexed { i, text -> writeText(Path(dir, "${i + 1}.json"), text) }

        assertTrue(backup.pending().isEmpty())
        assertTrue(SystemFileSystem.list(dir).isEmpty())
        assertEquals(5, logs.count("DeletedMarksBackup") { it.startsWith("A deleted records file could not be read; removed") })
    }

    @Test
    fun `a folder that is not there clears and lists as empty`() {
        assertTrue(backup.clear())
        assertTrue(backup.pending().isEmpty())
    }

    private fun writeText(path: Path, text: String) {
        SystemFileSystem.sink(path).buffered().use { it.writeString(text) }
    }

    private fun deleteTree(path: Path) {
        if (!SystemFileSystem.exists(path)) return
        if (SystemFileSystem.metadataOrNull(path)?.isDirectory == true) SystemFileSystem.list(path).forEach(::deleteTree)
        SystemFileSystem.delete(path)
    }
}
