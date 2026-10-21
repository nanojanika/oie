package ee.nano.util

import android.util.Log

object AndroidLogSink : AppLog.Sink {
    override fun write(priority: Int, tag: String, message: String, error: Throwable?) {
        when (priority) {
            Log.DEBUG -> Log.d(tag, message)
            Log.INFO -> Log.i(tag, message)
            Log.WARN -> if (error != null) Log.w(tag, message, error) else Log.w(tag, message)
            else -> if (error != null) Log.e(tag, message, error) else Log.e(tag, message)
        }
    }
}
