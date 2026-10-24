package ee.nano.sync

import android.app.Application
import com.google.firebase.firestore.FirebaseFirestoreException
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.recordingAppLog
import ee.nano.util.AppLog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class FirestoreErrorCodeTest {

    @After
    fun tearDown() = AppLog.resetForTests()

    @Test
    fun `a firestore failure's release line carries its status code and never the message`() {
        installFirestoreErrorCodes()
        recordingAppLog(debug = false) { lines ->
            AppLog.w(
                "T",
                "DiaryEntry upload failed",
                FirebaseFirestoreException("marks/uid-123/diaryEntries/7", FirebaseFirestoreException.Code.PERMISSION_DENIED)
            )
            AppLog.e("T", "Load failed", IllegalStateException("uid-123"))

            assertEquals(
                listOf(
                    "DiaryEntry upload failed (FirebaseFirestoreException PERMISSION_DENIED)",
                    "Load failed (IllegalStateException)"
                ),
                lines.map { it.message }
            )
        }
    }
}
