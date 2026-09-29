package ee.nano.testsupport

import ee.nano.util.AppLog

data class RecordedLog(val priority: Int, val tag: String, val message: String, val error: Throwable?)

internal inline fun <T> recordingAppLog(debug: Boolean = true, block: (lines: List<RecordedLog>) -> T): T {
    val lines = mutableListOf<RecordedLog>()
    AppLog.debug = debug
    AppLog.sink = AppLog.Sink { priority, tag, message, error -> synchronized(lines) { lines += RecordedLog(priority, tag, message, error) } }
    try {
        return block(lines)
    } finally {
        AppLog.resetForTests()
    }
}

class AppLogRule(private val debug: Boolean = true) : org.junit.rules.TestWatcher() {
    private val recorded = mutableListOf<RecordedLog>()

    val lines: List<RecordedLog> get() = synchronized(recorded) { recorded.toList() }

    override fun starting(description: org.junit.runner.Description) {
        AppLog.debug = debug
        AppLog.sink = AppLog.Sink { priority, tag, message, error ->
            synchronized(recorded) { recorded += RecordedLog(priority, tag, message, error) }
        }
    }

    override fun finished(description: org.junit.runner.Description) = AppLog.resetForTests()

    fun count(tag: String, text: String): Int = count(tag) { it == text }

    fun count(tag: String, predicate: (String) -> Boolean): Int =
        lines.count { it.tag == tag && predicate(it.rendered) }

    private val RecordedLog.rendered: String
        get() = error?.let { "$message: ${runCatching { it.message }.getOrNull() ?: it}" } ?: message
}
