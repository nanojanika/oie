package ee.nano.data.repository

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import ee.nano.testsupport.RobolectricSdk
import kotlinx.io.buffered
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class AndroidCsvFilePlatformTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val context: Application get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `a share file gets a content uri under the pollen_exports share path and nothing else in the cache does`() {
        val file = File(context.cacheDir, "${CsvFileWriterImpl.SHARE_DIR}/0f3c/pollen-export-ann.csv")
            .apply {
                parentFile!!.mkdirs()
                writeText("x")
            }

        val uri = AndroidCsvFilePlatform(context).shareUriFor(file.absolutePath)

        assertEquals("content://${context.packageName}.fileprovider/pollen_exports/0f3c/pollen-export-ann.csv", uri)
        for (name in listOf("pollen-export-legacy.csv", "pending-save/pending-1.csv")) {
            val outside = File(context.cacheDir, name).apply {
                parentFile!!.mkdirs()
                writeText("x")
            }
            try {
                AndroidCsvFilePlatform(context).shareUriFor(outside.absolutePath)
                fail("$name is outside the share folder")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun `a picked document is opened to truncate, so a shorter export leaves none of the old file`() {
        RecordingDocumentProvider.modes.clear()
        RecordingDocumentProvider.file = temp.newFile("picked.csv").apply { writeText("a much longer earlier export\n") }
        Robolectric.setupContentProvider(RecordingDocumentProvider::class.java, AUTHORITY)

        AndroidCsvFilePlatform(context).openDocument("content://$AUTHORITY/document/42")!!.buffered().use { it.write("new\n".toByteArray()) }

        assertEquals(listOf(AndroidCsvFilePlatform.DOCUMENT_WRITE_MODE), RecordingDocumentProvider.modes)
        assertEquals("new\n", RecordingDocumentProvider.file.readText())
    }

    class RecordingDocumentProvider : ContentProvider() {
        override fun onCreate() = true

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            modes += mode
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
        }

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? = null
        override fun getType(uri: Uri): String = "text/csv"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

        companion object {
            lateinit var file: File
            val modes = mutableListOf<String>()
        }
    }

    private companion object {
        const val AUTHORITY = "test.documents"
    }
}
