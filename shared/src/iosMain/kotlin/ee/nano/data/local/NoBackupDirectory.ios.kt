package ee.nano.data.local

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import ee.nano.util.AppLog
import kotlinx.io.IOException
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.posix.O_CREAT
import platform.posix.O_TRUNC
import platform.posix.O_WRONLY
import platform.posix.EINTR
import platform.posix.F_FULLFSYNC
import platform.posix.close
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.fsync
import platform.posix.open
import platform.posix.remove
import platform.posix.rename
import platform.posix.write

@OptIn(ExperimentalForeignApi::class)
internal actual fun writeFileAtomically(path: String, bytes: ByteArray) {
    val tmp = "$path.tmp"
    try {
        val fd = open(tmp, O_WRONLY or O_CREAT or O_TRUNC, OWNER_READ_WRITE_FILE_MODE)
        ensure(fd >= 0) { "cannot open $tmp" }
        try {
            var written = 0
            bytes.usePinned { pinned ->
                while (written < bytes.size) {
                    val n = write(fd, pinned.addressOf(written), (bytes.size - written).toULong())
                    if (n < 0 && errno == EINTR) continue
                    ensure(n > 0) { "cannot write $tmp" }
                    written += n.toInt()
                }
            }
            ensure(fcntl(fd, F_FULLFSYNC) != -1 || fsync(fd) == 0) { "cannot sync $tmp" }
        } finally {
            close(fd)
        }
        ensure(rename(tmp, path) == 0) { "$path could not be renamed into place" }
    } finally {
        remove(tmp)
    }
}

private inline fun ensure(ok: Boolean, what: () -> String) {
    if (!ok) throw IOException(what())
}

@OptIn(ExperimentalForeignApi::class)
internal fun iosNoBackupDirectory(base: String = applicationSupportDirectory()): NoBackupDirectory {
    val path = "$base/$NO_BACKUP_FOLDER"
    val made = NSFileManager.defaultManager.createDirectoryAtPath(path, withIntermediateDirectories = true, attributes = null, error = null)
    if (!made) AppLog.w(TAG, "The no-backup folder could not be made")
    excludeFromBackup(path)
    return NoBackupDirectory(path)
}

@OptIn(ExperimentalForeignApi::class)
internal fun excludeFromBackup(path: String): Boolean {
    val excluded = NSURL.fileURLWithPath(path).setResourceValue(NSNumber(bool = true), forKey = NSURLIsExcludedFromBackupKey, error = null)
    if (!excluded) AppLog.w(TAG, "A path could not be excluded from backup")
    return excluded
}

@OptIn(ExperimentalForeignApi::class)
internal fun isExcludedFromBackup(path: String): Boolean =
    (NSURL.fileURLWithPath(path).resourceValuesForKeys(listOf(NSURLIsExcludedFromBackupKey), error = null)
        ?.get(NSURLIsExcludedFromBackupKey) as? NSNumber)?.boolValue == true

@OptIn(ExperimentalForeignApi::class)
internal fun applicationSupportDirectory(): String {
    val directory = NSFileManager.defaultManager.URLForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )
    return requireNotNull(directory?.path) { "no Application Support directory" }
}

private const val TAG = "NoBackupDirectory"

private const val NO_BACKUP_FOLDER = "no_backup"

private const val OWNER_READ_WRITE_FILE_MODE = 0x180
