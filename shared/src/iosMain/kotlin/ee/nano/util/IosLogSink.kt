package ee.nano.util

import platform.Foundation.NSLog

object IosLogSink : AppLog.Sink {
    override fun write(priority: Int, tag: String, message: String, error: Throwable?) {
        val level = when (priority) {
            AppLog.PRIORITY_DEBUG -> "D"
            AppLog.PRIORITY_INFO -> "I"
            AppLog.PRIORITY_WARN -> "W"
            else -> "E"
        }
        NSLog(nsLogFormatLiteral("$level/$tag: $message"))
        if (error != null) NSLog(nsLogFormatLiteral(error.stackTraceToString()))
    }
}
