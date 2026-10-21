package ee.nano.util

import androidx.annotation.VisibleForTesting
import kotlin.concurrent.Volatile

object AppLog {

    fun interface Sink {
        fun write(priority: Int, tag: String, message: String, error: Throwable?)
    }

    internal const val PRIORITY_DEBUG = 3
    internal const val PRIORITY_INFO = 4
    internal const val PRIORITY_WARN = 5
    internal const val PRIORITY_ERROR = 6

    private const val DEBUG_DEFAULT = false

    private val NO_ERROR_CODE: (Throwable) -> String? = { null }

    @VisibleForTesting
    @Volatile
    internal var debug: Boolean = DEBUG_DEFAULT

    @VisibleForTesting
    @Volatile
    internal var sink: Sink = PrintlnSink

    @Volatile
    var errorCodeOf: (Throwable) -> String? = NO_ERROR_CODE

    fun install(debug: Boolean, sink: Sink) {
        this.debug = debug
        this.sink = sink
    }

    fun d(tag: String, message: () -> String) {
        if (debug) emit(PRIORITY_DEBUG, tag, build(message) ?: return, null)
    }

    fun i(tag: String, message: () -> String) {
        if (debug) emit(PRIORITY_INFO, tag, build(message) ?: return, null)
    }

    fun w(tag: String, message: String, error: Throwable? = null, detail: (() -> String)? = null) =
        report(PRIORITY_WARN, tag, message, error, detail)

    fun e(tag: String, message: String, error: Throwable? = null, detail: (() -> String)? = null) =
        report(PRIORITY_ERROR, tag, message, error, detail)

    private fun report(priority: Int, tag: String, message: String, error: Throwable?, detail: (() -> String)?) {
        if (debug) {
            val full = detail?.let { d -> build(d)?.let { "$message: $it" } } ?: message
            emit(priority, tag, full, error)
        } else {
            val safe = error?.let { "$message (${releaseSummary(it)})" } ?: message
            emit(priority, tag, safe, null)
        }
    }

    private fun releaseSummary(error: Throwable): String {
        val name = throwableClassName(error)
        val code = runCatching { errorCodeOf(error) }.getOrNull()
        return if (code != null) "$name $code" else name
    }

    private fun build(message: () -> String): String? =
        try {
            message()
        } catch (_: Exception) {
            null
        }

    private fun emit(priority: Int, tag: String, message: String, error: Throwable?) {
        try {
            sink.write(priority, tag, message, error)
        } catch (_: Exception) {
        }
    }

    @VisibleForTesting
    internal fun resetForTests() {
        debug = DEBUG_DEFAULT
        sink = PrintlnSink
        errorCodeOf = NO_ERROR_CODE
    }

    private object PrintlnSink : Sink {
        override fun write(priority: Int, tag: String, message: String, error: Throwable?) {
            val level = when (priority) {
                PRIORITY_DEBUG -> "D"
                PRIORITY_INFO -> "I"
                PRIORITY_WARN -> "W"
                else -> "E"
            }
            println("$level/$tag: $message")
            if (error != null) println(error.stackTraceToString())
        }
    }
}

internal expect fun throwableClassName(error: Throwable): String
