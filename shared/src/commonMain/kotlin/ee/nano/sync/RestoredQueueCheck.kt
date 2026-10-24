package ee.nano.sync

import ee.nano.util.AppLog
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException

internal const val OUTBOX_CHECKED_MARKER = "outbox_checked_on_this_install"
internal const val TOMBSTONES_CHECKED_MARKER = "tombstones_checked_on_this_install"

internal class RestoredQueueCheck(
    private val markerExists: () -> Boolean,
    private val writeMarker: () -> Unit,
    installedAt: () -> Long,
) {
    private val lock = SynchronizedObject()
    private val installedAt by lazy(installedAt)
    private var open: Boolean? = null

    fun onQueueRead(stamps: Collection<Long>) = synchronized(lock) {
        if (isOpen() && stamps.none { it < installedAt }) {
            try {
                writeMarker()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "restore check marker not written", e)
                return@synchronized
            }
            open = false
        }
    }

    fun needsCheck(stamp: Long): Boolean = synchronized(lock) { isOpen() && stamp < installedAt }

    private fun isOpen(): Boolean = open ?: (!markerExists()).also { open = it }

    private companion object {
        const val TAG = "RestoredQueueCheck"
    }
}
