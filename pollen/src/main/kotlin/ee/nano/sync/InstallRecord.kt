package ee.nano.sync

import android.content.Context
import ee.nano.util.AppLog
import java.io.File
import java.io.IOException
import java.util.UUID

internal interface InstallRecord {
    val installId: String

    fun registeredOn(): String?

    fun markRegistered(value: String)
}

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
