package ee.nano.sync

import ee.nano.util.AppLog
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal interface InstallRecord {
    val installId: String
    fun registeredOn(): String?
    fun markRegistered(value: String)
}

@OptIn(ExperimentalUuidApi::class)
internal class StoredInstallRecord(
    private val read: (name: String) -> String?,
    private val write: (name: String, text: String) -> Boolean,
    private val newId: () -> String = { Uuid.random().toString() },
) : InstallRecord {

    override val installId: String by lazy {
        read(ID_FILE)?.trim()?.takeIf { it.isNotEmpty() }
            ?: newId().also { if (!write(ID_FILE, it)) AppLog.w(TAG, "The install id could not be stored") }
    }

    override fun registeredOn(): String? = read(REGISTERED_FILE)?.trim()

    override fun markRegistered(value: String) {
        if (!write(REGISTERED_FILE, value)) AppLog.w(TAG, "The install registration could not be stored")
    }

    companion object {
        private const val TAG = "InstallRecord"
        const val ID_FILE = "install_id"
        const val REGISTERED_FILE = "install_registered_on"
    }
}
