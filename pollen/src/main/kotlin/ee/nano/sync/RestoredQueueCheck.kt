package ee.nano.sync

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import ee.nano.util.AppLog
import java.io.File
import java.io.IOException

internal const val OUTBOX_CHECKED_MARKER = "outbox_checked_on_this_install"
internal const val TOMBSTONES_CHECKED_MARKER = "tombstones_checked_on_this_install"

internal class RestoredQueueCheck(markerFile: () -> File, installedAt: () -> Long) {

    private val lock = Any()

    private val marker by lazy(markerFile)
    private val installedAt by lazy(installedAt)

    private var open: Boolean? = null

    fun onQueueRead(stamps: Collection<Long>) {
        synchronized(lock) {
            if (isOpen() && stamps.none { it < installedAt }) close()
        }
    }

    fun needsCheck(stamp: Long): Boolean = synchronized(lock) { isOpen() && stamp < installedAt }

    private fun isOpen(): Boolean = open ?: (!marker.exists()).also { open = it }

    private fun close() {
        try {
            marker.parentFile?.mkdirs()
            marker.createNewFile()
        } catch (e: IOException) {
            markerNotWritten(e)
            return
        } catch (e: SecurityException) {
            markerNotWritten(e)
            return
        }
        open = false
    }

    private fun markerNotWritten(e: Exception) = AppLog.w(TAG, "restore check marker not written", e)

    private companion object {
        const val TAG = "RestoredQueueCheck"
    }
}

internal fun firstInstallTime(context: Context): Long =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0)).firstInstallTime
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
    }
