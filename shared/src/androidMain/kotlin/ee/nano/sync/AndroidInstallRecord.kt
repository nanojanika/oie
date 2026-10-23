package ee.nano.sync

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import ee.nano.util.AppLog
import java.io.File
import java.io.IOException
import java.util.UUID

internal class NoBackupInstallRecord(private val context: Context) : InstallRecord {

    override val installId: String by lazy {
        try {
            val file = file(ID_FILE)
            file.takeIf { it.exists() }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
                ?: UUID.randomUUID().toString().also { file.writeText(it) }
        } catch (e: IOException) {
            AppLog.w(TAG, "The install id could not be stored", e)
            UUID.randomUUID().toString()
        }
    }

    override fun registeredOn(): String? = try {
        file(REGISTERED_FILE).takeIf { it.exists() }?.readText()?.trim()
    } catch (e: IOException) {
        AppLog.w(TAG, "The install registration could not be read", e)
        null
    }

    override fun markRegistered(value: String) {
        try {
            file(REGISTERED_FILE).writeText(value)
        } catch (e: IOException) {
            AppLog.w(TAG, "The install registration could not be stored", e)
        }
    }

    private fun file(name: String) = File(context.noBackupFilesDir.path, name)

    private companion object {
        const val TAG = "InstallRecord"
        const val ID_FILE = "install_id"
        const val REGISTERED_FILE = "install_registered_on"
    }
}

internal fun firstInstallTime(context: Context): Long =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0)).firstInstallTime
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
    }
