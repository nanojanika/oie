package ee.nano.util

import android.util.Log
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AppLogTest {

    private data class Line(val priority: Int, val tag: String, val message: String, val error: Throwable?)

    private val lines = mutableListOf<Line>()

    private fun record(debug: Boolean) {
        AppLog.debug = debug
        AppLog.sink = AppLog.Sink { priority, tag, message, error -> lines += Line(priority, tag, message, error) }
    }

    @AfterTest
    fun tearDown() = AppLog.resetForTests()

    @Test
    fun `release drops debug and info lines without building their message`() {
        record(debug = false)
        var built = false

        AppLog.d("T") {
            built = true
            "Synced reminder for Mari at 08:00"
        }
        AppLog.i("T") {
            built = true
            "entry 7"
        }

        assertTrue(lines.isEmpty())
        assertEquals(false, built)
    }

    @Test
    fun `debug writes debug and info lines`() {
        record(debug = true)

        AppLog.d("T") { "Synced reminder for Mari at 08:00" }
        AppLog.i("T") { "entry 7" }

        assertEquals(
            listOf(Line(Log.DEBUG, "T", "Synced reminder for Mari at 08:00", null), Line(Log.INFO, "T", "entry 7", null)),
            lines
        )
    }

    @Test
    fun `release warnings keep the fixed message and the exception class only`() {
        record(debug = false)
        var detailBuilt = false
        val error = IllegalStateException("PERMISSION_DENIED on marks/uid-123/diaryEntries/7")

        AppLog.w("T", "DiaryEntry upload failed", error) {
            detailBuilt = true
            "entry 7 of uid-123"
        }
        AppLog.e("T", "Load failed")

        assertEquals(
            listOf(
                Line(Log.WARN, "T", "DiaryEntry upload failed (IllegalStateException)", null),
                Line(Log.ERROR, "T", "Load failed", null)
            ),
            lines
        )
        assertEquals(false, detailBuilt)
        assertTrue(lines.none { "uid-123" in it.message })
    }

    @Test
    fun `debug warnings add the detail and the throwable`() {
        record(debug = true)
        val error = IllegalStateException("boom")

        AppLog.w("T", "DiaryEntry upload failed", error) { "entry 7" }

        val line = lines.single()
        assertEquals(Log.WARN, line.priority)
        assertEquals("DiaryEntry upload failed: entry 7", line.message)
        assertSame(error, line.error)
    }

    @Test
    fun `a throwing message or detail lambda is dropped - not thrown`() {
        record(debug = true)

        AppLog.d("T") { error("lateinit not ready") }
        AppLog.w("T", "upload failed") { error("lateinit not ready") }

        assertEquals(listOf(Line(Log.WARN, "T", "upload failed", null)), lines)
    }

    @Test
    fun `release names an anonymous exception by its full class name`() {
        record(debug = false)

        AppLog.w("T", "failed", object : RuntimeException("uid-123") {})

        val message = lines.single().message
        assertTrue(message.startsWith("failed (ee.nano.util.AppLogTest"), message)
        assertTrue("uid-123" !in message)
    }

    @Test
    fun `a failing sink never reaches the caller`() {
        AppLog.debug = true
        AppLog.sink = AppLog.Sink { _, _, _, _ -> throw RuntimeException("Method w in android.util.Log not mocked.") }

        AppLog.w("T", "failed", IllegalStateException())
        AppLog.d("T") { "debug" }
    }

    @Test
    fun `the default sink tolerates the unmocked android Log of JVM tests`() {
        AppLog.resetForTests()
        AppLog.install(debug = true, sink = AndroidLogSink)

        AppLog.e("T", "failed", IllegalStateException())
        AppLog.d("T") { "debug" }
    }
}
