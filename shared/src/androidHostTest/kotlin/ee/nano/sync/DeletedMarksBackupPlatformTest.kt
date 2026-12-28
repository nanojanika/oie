package ee.nano.sync

import com.google.firebase.Timestamp
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.GeoPoint
import ee.nano.testsupport.AppLogRule
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DeletedMarksBackupPlatformTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @get:Rule
    val appLog = AppLogRule()

    private val dir get() = File(tmp.root, DeletedMarksBackup.DIR_NAME)
    private val backup get() = DeletedMarksBackup(dir.path)

    @Test
    fun `every value a mark holds comes back with its type`() {
        val data = mapOf<String, Any?>(
            "text" to "Pea valutab",
            "flag" to true,
            "count" to 7L,
            "dose" to 0.1,
            "updatedAt" to Timestamp(1_761_000_000L, 123_456_789),
            "none" to null,
            "symptoms" to listOf(1L, "x", null, mapOf("id" to 2L)),
            "nested" to mapOf("a" to listOf(Timestamp(1L, 0))),
            "place" to GeoPoint(59.43, 24.75),
        )
        backup.save("uid", mapOf("marks/uid/diaryEntries/1" to RawDocumentData(data).kept()))

        val read = backup.pending().single().second.docs.getValue("marks/uid/diaryEntries/1")

        assertEquals(data, rawDocumentDataOf(read).native)
    }

    @Test
    fun `bytes come back as a blob`() {
        val blob = mockk<Blob> { every { toBytes() } returns byteArrayOf(1, -2, 127) }
        mockkStatic(Blob::class)
        try {
            every { Blob.fromBytes(any()) } answers { blob }
            backup.save("uid", mapOf("marks/uid/symptomMarks/1" to RawDocumentData(mapOf("bytes" to blob)).kept()))
            val read = backup.pending().single().second.docs.getValue("marks/uid/symptomMarks/1")
            assertTrue((rawDocumentDataOf(read).native as Map<*, *>)["bytes"] === blob)
            verify { Blob.fromBytes(byteArrayOf(1, -2, 127)) }
        } finally {
            unmockkStatic(Blob::class)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a value no mark holds is not kept`() {
        RawDocumentData(mapOf("ref" to mockk<DocumentReference>())).kept()
    }

    @Test
    fun `a batch that cannot be read now is skipped but kept`() {
        backup.save("uid", mapOf("marks/uid/symptomMarks/3" to emptyMap()))
        val left = dir.listFiles()!!.single()

        left.setReadable(false)
        try {
            assertTrue("unreadable now", backup.pending().isEmpty())
            assertTrue("but kept", left.exists())
        } finally {
            left.setReadable(true)
        }
        assertEquals(1, backup.pending().size)
        assertEquals(1, appLog.count("DeletedMarksBackup") { it.startsWith("A deleted records file could not be read now; kept") })
    }

    @Test
    fun `a readable copy turns a value of no kept type into null and leaves out a key that is no string`() {
        val data = mapOf<Any?, Any?>(
            "createdAt" to Timestamp(1_761_000_000L, 123_000_000),
            "symptoms" to listOf(mapOf("symptomId" to 11L, "ref" to mockk<DocumentReference>()), mockk<DocumentReference>()),
            7L to "no string key",
            "dose" to 0.5,
        )

        assertEquals(
            mapOf(
                "createdAt" to KeptTimestamp(1_761_000_000L, 123_000_000),
                "symptoms" to listOf(mapOf("symptomId" to 11L, "ref" to null), null),
                "dose" to 0.5,
            ),
            RawDocumentData(data).readable(),
        )
        assertTrue(runCatching { RawDocumentData(data).kept() }.exceptionOrNull() is IllegalArgumentException)
    }
}
