package ee.nano.testsupport

import ee.nano.util.AppLog

data class RecordedLog(val priority: Int, val tag: String, val message: String, val error: Throwable?)

internal inline fun <T> recordingAppLog(debug: Boolean = true, block: (lines: List<RecordedLog>) -> T): T {
    val lines = mutableListOf<RecordedLog>()
    AppLog.debug = debug
    AppLog.sink = AppLog.Sink { priority, tag, message, error -> lines += RecordedLog(priority, tag, message, error) }
    try {
        return block(lines)
    } finally {
        AppLog.resetForTests()
    }
}

class AppLogRecorder(private val debug: Boolean = true) {
    private val recorded = mutableListOf<RecordedLog>()

    val lines: List<RecordedLog> get() = recorded.toList()

    fun start() {
        recorded.clear()
        AppLog.debug = debug
        AppLog.sink = AppLog.Sink { priority, tag, message, error ->
            recorded += RecordedLog(priority, tag, message, error)
        }
    }

    fun stop() = AppLog.resetForTests()

    fun count(tag: String, text: String): Int = count(tag) { it == text }

    fun count(tag: String, predicate: (String) -> Boolean): Int =
        lines.count { it.tag == tag && predicate(it.rendered) }

    private val RecordedLog.rendered: String
        get() = error?.let { "$message: ${runCatching { it.message }.getOrNull() ?: it}" } ?: message
}
