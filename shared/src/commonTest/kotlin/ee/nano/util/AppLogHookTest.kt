package ee.nano.util

import ee.nano.testsupport.recordingAppLog
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AppLogHookTest {

    @AfterTest
    fun tearDown() = AppLog.resetForTests()

    @Test
    fun `a release line appends the installed status code after the class and never the message`() {
        AppLog.errorCodeOf = { error -> if (error is IllegalStateException) "PERMISSION_DENIED" else null }
        recordingAppLog(debug = false) { lines ->
            AppLog.w("T", "DiaryEntry upload failed", IllegalStateException("marks/uid-123/diaryEntries/7"))
            AppLog.e("T", "Load failed", IllegalArgumentException("uid-123"))

            assertEquals(
                listOf("DiaryEntry upload failed (IllegalStateException PERMISSION_DENIED)", "Load failed (IllegalArgumentException)"),
                lines.map { it.message }
            )
        }
    }

    @Test
    fun `a status-code reader that throws counts as no code`() {
        AppLog.errorCodeOf = { error("reader broke") }
        recordingAppLog(debug = false) { lines ->
            AppLog.w("T", "failed", IllegalStateException("boom"))

            assertEquals("failed (IllegalStateException)", lines.single().message)
        }
    }

    @Test
    fun `install sets the gate and the sink and resetForTests clears the hook`() {
        val written = mutableListOf<String>()
        AppLog.install(debug = true, sink = AppLog.Sink { _, _, message, _ -> written += message })
        AppLog.errorCodeOf = { "CODE" }

        AppLog.d("T") { "debug line" }
        assertEquals(listOf("debug line"), written)

        AppLog.resetForTests()
        recordingAppLog(debug = false) { lines ->
            AppLog.w("T", "failed", IllegalStateException("boom"))
            assertEquals("failed (IllegalStateException)", lines.single().message, "the reader is gone")
        }
        AppLog.d("T") { "after the reset" }
        assertEquals(listOf("debug line"), written, "the installed sink is gone")
    }
}
