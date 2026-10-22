package ee.nano.sync

import com.google.firebase.Timestamp
import ee.nano.testsupport.AppLogRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class DeletedMarksBackupTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @get:Rule
    val appLog = AppLogRule()

    private val dir get() = File(tmp.root, DeletedMarksBackup.DIR_NAME)
    private val backup get() = DeletedMarksBackup(dir)

    @Test
    fun `every value a mark holds comes back with its type`() {
        val data = mapOf<String, Any?>(
            "text" to "Pea valutab",
            "flag" to true,
            "count" to 7L,
            "small" to 3,
            "dose" to 0.1,
            "nan" to Double.NaN,
            "updatedAt" to Timestamp(1_761_000_000L, 123_456_789),
            "none" to null,
            "symptoms" to listOf(1L, "x", null, mapOf("id" to 2L)),
            "nested" to mapOf("a" to listOf(Timestamp(1L, 0))),
            "place" to com.google.firebase.firestore.GeoPoint(59.43, 24.75),
        )
        backup.save("uid", mapOf("marks/uid/diaryEntries/1" to data))

        val (_, batch) = DeletedMarksBackup(dir).pending().single()

        assertEquals("uid", batch.uid)
        val read = batch.docs.getValue("marks/uid/diaryEntries/1")
        assertEquals(data - "small" - "nan", read - "small" - "nan")
        assertEquals("an Int is kept as Firestore's Long", 3L, read["small"])
        assertTrue((read["nan"] as Double).isNaN())
    }

    @Test
    fun `bytes come back as a blob`() {
        val blob = io.mockk.mockk<com.google.firebase.firestore.Blob> { io.mockk.every { toBytes() } returns byteArrayOf(1, -2, 127) }
        io.mockk.mockkStatic(com.google.firebase.firestore.Blob::class)
        try {
            io.mockk.every { com.google.firebase.firestore.Blob.fromBytes(any()) } answers { blob }
            backup.save("uid", mapOf("marks/uid/quickMarks/1" to mapOf("bytes" to blob)))
            assertTrue(backup.pending().single().second.docs.getValue("marks/uid/quickMarks/1")["bytes"] === blob)
            io.mockk.verify { com.google.firebase.firestore.Blob.fromBytes(byteArrayOf(1, -2, 127)) }
        } finally {
            io.mockk.unmockkStatic(com.google.firebase.firestore.Blob::class)
        }
    }

    @Test
    fun `each batch is its own file, read oldest first, and nothing is left half written`() {
        backup.save("uid", mapOf("marks/uid/quickMarks/1" to mapOf("i" to 1L)))
        backup.save("uid", mapOf("marks/uid/quickMarks/2" to mapOf("i" to 2L)))
        backup.save("uid", emptyMap())

        assertEquals(listOf("1", "2"), dir.list()!!.map { it.substringBefore('-') }.sorted())
        assertEquals(listOf(setOf("marks/uid/quickMarks/1"), setOf("marks/uid/quickMarks/2")), backup.pending().map { it.second.docs.keys })
    }

    @Test
    fun `written-back documents leave their batch, an emptied batch goes, and clear removes them all`() {
        backup.save("uid", mapOf("marks/uid/quickMarks/1" to emptyMap(), "marks/uid/quickMarks/2" to emptyMap()))
        backup.save("uid", mapOf("marks/uid/quickMarks/3" to emptyMap()))

        val (first, second) = backup.pending().map { it.first }
        backup.remove(first, setOf("marks/uid/quickMarks/1", "marks/uid/quickMarks/3"))
        assertEquals("only from the file named", listOf(setOf("marks/uid/quickMarks/2"), setOf("marks/uid/quickMarks/3")), backup.pending().map { it.second.docs.keys })
        backup.remove(second, setOf("marks/uid/quickMarks/3"))
        assertEquals(listOf(setOf("marks/uid/quickMarks/2")), backup.pending().map { it.second.docs.keys })

        File(dir, "9.json.tmp").writeText("left by a process death")
        assertTrue(backup.clear())
        assertTrue("the temporary file goes too", dir.list().isNullOrEmpty())
        assertTrue(backup.pending().isEmpty())
    }

    @Test
    fun `a document holding a value marks never hold is left out, and a directory that cannot be made fails the save`() {
        backup.save("uid", mapOf("marks/uid/quickMarks/1" to mapOf("x" to Any()), "marks/uid/quickMarks/2" to mapOf("i" to 2L)))
        assertEquals(listOf(setOf("marks/uid/quickMarks/2")), backup.pending().map { it.second.docs.keys })
        assertEquals(1, appLog.count("DeletedMarksBackup") { it.startsWith("A deleted record holds a value") })
        assertTrue(backup.clear())
        dir.delete()

        tmp.root.resolve(DeletedMarksBackup.DIR_NAME).writeText("a file in the way")
        val blocked = runCatching { backup.save("uid", mapOf("marks/uid/quickMarks/1" to emptyMap())) }.exceptionOrNull()
        assertTrue(blocked is IOException)
    }

    @Test
    fun `an unreadable batch is logged and removed`() {
        dir.mkdirs()
        File(dir, "1.json").writeText("{\"uid\":\"uid\"}")
        File(dir, "2.json").writeText("not json")
        backup.save("uid", mapOf("marks/uid/quickMarks/3" to emptyMap()))

        assertEquals(listOf("uid"), backup.pending().map { it.second.uid })
        val left = dir.listFiles()!!.single()
        assertTrue(left.name.startsWith("3-"))

        left.setReadable(false)
        assertTrue("unreadable now", backup.pending().isEmpty())
        assertTrue("but kept", left.exists())
        left.setReadable(true)
        assertEquals(2, appLog.count("DeletedMarksBackup") { it.startsWith("A deleted records file could not be read; removed") })
    }
}
