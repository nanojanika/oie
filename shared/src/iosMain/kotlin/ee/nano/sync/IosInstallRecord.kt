package ee.nano.sync

import ee.nano.util.AppLog
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileCreationDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class, ExperimentalUuidApi::class)
internal class IosInstallRecord(private val directory: String = iosNoBackupDirectory()) : InstallRecord {

    override val installId: String by lazy {
        read(ID_FILE)?.takeIf { it.isNotEmpty() }
            ?: Uuid.random().toString().also { if (!write(ID_FILE, it)) AppLog.w(TAG, "The install id could not be stored") }
    }

    override fun registeredOn(): String? = read(REGISTERED_FILE)

    override fun markRegistered(value: String) {
        if (!write(REGISTERED_FILE, value)) AppLog.w(TAG, "The install registration could not be stored")
    }

    private fun read(name: String): String? =
        NSString.stringWithContentsOfFile("$directory/$name", NSUTF8StringEncoding, null)?.trim()

    private fun write(name: String, text: String): Boolean =
        NSString.create(string = text).writeToFile("$directory/$name", atomically = true, encoding = NSUTF8StringEncoding, error = null)

    private companion object {
        const val TAG = "InstallRecord"
        const val ID_FILE = "install_id"
        const val REGISTERED_FILE = "install_registered_on"
    }
}

internal fun iosNoBackupDirectory(): String =
    NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).first() as String

@OptIn(ExperimentalForeignApi::class)
internal fun iosFirstInstallTimeMillis(): Long {
    val documents = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).first() as String
    val created = NSFileManager.defaultManager.attributesOfItemAtPath(documents, error = null)?.get(NSFileCreationDate) as? NSDate
    return ((created ?: NSDate()).timeIntervalSince1970 * 1000).toLong()
}

internal fun iosRestoredQueueCheck(markerName: String): RestoredQueueCheck {
    val path = "${iosNoBackupDirectory()}/$markerName"
    return RestoredQueueCheck(
        markerExists = { NSFileManager.defaultManager.fileExistsAtPath(path) },
        writeMarker = { NSFileManager.defaultManager.createFileAtPath(path, contents = null, attributes = null) },
        installedAt = ::iosFirstInstallTimeMillis,
    )
}
