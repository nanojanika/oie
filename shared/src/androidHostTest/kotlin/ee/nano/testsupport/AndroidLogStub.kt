package ee.nano.testsupport

import android.util.Log
import ee.nano.util.AppLog
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.rules.TestWatcher
import org.junit.runner.Description

fun stubAndroidLog() {
    mockkStatic(Log::class)
    every { Log.w(any(), any<String>()) } returns 0
    every { Log.w(any(), any<Throwable>()) } returns 0
    every { Log.w(any(), any<String>(), any()) } returns 0
    every { Log.e(any(), any()) } returns 0
    every { Log.e(any(), any(), any()) } returns 0
    every { Log.i(any(), any()) } returns 0
    every { Log.d(any(), any()) } returns 0
}

fun unstubAndroidLog() = unmockkStatic(Log::class)

class AppLogRule(private val debug: Boolean = true) : TestWatcher() {
    private val recorded = mutableListOf<RecordedLog>()

    val lines: List<RecordedLog>
        get() = synchronized(recorded) { recorded.toList() }

    override fun starting(description: Description) {
        AppLog.debug = debug
        AppLog.sink = AppLog.Sink { priority, tag, message, error ->
            synchronized(recorded) {
                recorded += RecordedLog(priority, tag, message, error)
            }
        }
    }

    override fun finished(description: Description) = AppLog.resetForTests()

    fun count(tag: String, text: String): Int = count(tag) { it == text }

    fun count(tag: String, predicate: (String) -> Boolean): Int =
        lines.count { it.tag == tag && predicate(it.rendered) }

    private val RecordedLog.rendered: String
        get() = error?.let { "$message: ${runCatching { it.message }.getOrNull() ?: it}" } ?: message
}
