package ee.nano.util

import android.util.Log
import androidx.annotation.VisibleForTesting
import com.google.firebase.firestore.FirebaseFirestoreException
import ee.nano.BuildConfig

object AppLog {

    fun interface Sink {
        fun write(priority: Int, tag: String, message: String, error: Throwable?)
    }

    @VisibleForTesting
    @Volatile
    internal var debug: Boolean = BuildConfig.DEBUG

    @VisibleForTesting
    @Volatile
    internal var sink: Sink = LogcatSink

    fun d(tag: String, message: () -> String) {
        if (debug) emit(Log.DEBUG, tag, build(message) ?: return, null)
    }

    fun i(tag: String, message: () -> String) {
        if (debug) emit(Log.INFO, tag, build(message) ?: return, null)
    }

    fun w(tag: String, message: String, error: Throwable? = null, detail: (() -> String)? = null) =
        report(Log.WARN, tag, message, error, detail)

    fun e(tag: String, message: String, error: Throwable? = null, detail: (() -> String)? = null) =
        report(Log.ERROR, tag, message, error, detail)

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
        val name = error.javaClass.simpleName.ifEmpty { error.javaClass.name }
        val code = runCatching { (error as? FirebaseFirestoreException)?.code?.name }.getOrNull()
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
        debug = BuildConfig.DEBUG
        sink = LogcatSink
    }

    private object LogcatSink : Sink {
        override fun write(priority: Int, tag: String, message: String, error: Throwable?) {
            when (priority) {
                Log.DEBUG -> Log.d(tag, message)
                Log.INFO -> Log.i(tag, message)
                Log.WARN -> if (error != null) Log.w(tag, message, error) else Log.w(tag, message)
                else -> if (error != null) Log.e(tag, message, error) else Log.e(tag, message)
            }
        }
    }
}
