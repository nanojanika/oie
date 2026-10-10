package ee.nano.data.repository

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class AndroidCsvFilePlatformTest {

    @Test
    fun `a share file gets a content uri under the oie_exports cache path`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val file = File(context.cacheDir, "${CsvFileWriterImpl.SHARE_DIR}/0f3c/oie-export-ann.csv")
            .apply { parentFile!!.mkdirs(); writeText("x") }

        val uri = AndroidCsvFilePlatform(context).shareUriFor(file)

        assertEquals("content://${context.packageName}.fileprovider/oie_exports/share/0f3c/oie-export-ann.csv", uri)
    }
}
