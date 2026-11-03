package ee.nano.sync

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

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosInstallRecord(directory: String = iosNoBackupDirectory()) :
    InstallRecord by StoredInstallRecord(
        read = { name -> NSString.stringWithContentsOfFile("$directory/$name", NSUTF8StringEncoding, null) },
        write = { name, text ->
            NSString.create(string = text).writeToFile("$directory/$name", atomically = true, encoding = NSUTF8StringEncoding, error = null)
        },
    )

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
