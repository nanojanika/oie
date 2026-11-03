package ee.nano.di.metro

import ee.nano.data.local.FileKeyValueStore
import ee.nano.data.local.LegacyKeyValues
import ee.nano.data.local.NoBackupDirectory
import ee.nano.data.local.UserDefaultsStore
import ee.nano.data.local.applicationSupportDirectory
import ee.nano.data.local.excludeFromBackup
import ee.nano.notification.IOS_REMINDER_PLAN_PREFS
import ee.nano.notification.InstallReplanMarker
import ee.nano.notification.REMINDER_FIRE_LOG_PREFS
import ee.nano.sync.OUTBOX_CHECKED_MARKER
import ee.nano.sync.StoredInstallRecord
import ee.nano.sync.TOMBSTONES_CHECKED_MARKER
import ee.nano.util.AppLog
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

internal class IosInstallFolder(val noBackup: NoBackupDirectory, val existedBefore: Boolean) {

    val fireLog: FileKeyValueStore by lazy { keyValueStore(REMINDER_FIRE_LOG_PREFS) }

    val reminderPlan: FileKeyValueStore by lazy { keyValueStore(IOS_REMINDER_PLAN_PREFS) }

    fun keyValueStore(name: String): FileKeyValueStore =
        FileKeyValueStore(noBackup.file("$name.json"), LegacyKeyValues(UserDefaultsStore(name), adopt = existedBefore))

    companion object {
        val INSTALL_FILES = listOf(
            StoredInstallRecord.ID_FILE,
            StoredInstallRecord.REGISTERED_FILE,
            InstallReplanMarker.FILE_NAME,
            OUTBOX_CHECKED_MARKER,
            TOMBSTONES_CHECKED_MARKER,
        )

        const val HEARTBEAT_FOLDER = "google-heartbeat-storage"
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun iosInstallFolder(
    noBackup: NoBackupDirectory,
    caches: String = cachesDirectory(),
    applicationSupport: String = applicationSupportDirectory(),
): IosInstallFolder {
    val files = NSFileManager.defaultManager
    for (name in IosInstallFolder.INSTALL_FILES) {
        val old = "$caches/$name"
        if (!files.fileExistsAtPath(old)) continue
        val new = noBackup.file(name)
        val moved = if (files.fileExistsAtPath(new)) {
            files.removeItemAtPath(old, error = null)
        } else {
            files.moveItemAtPath(old, toPath = new, error = null) || files.copyItemAtPath(old, toPath = new, error = null)
        }
        if (!moved) AppLog.w(TAG, "An install marker could not be moved out of Caches")
    }
    val existedBefore = IosInstallFolder.INSTALL_FILES.any { files.fileExistsAtPath(noBackup.file(it)) || files.fileExistsAtPath("$caches/$it") }
    val heartbeat = "$applicationSupport/${IosInstallFolder.HEARTBEAT_FOLDER}"
    if (files.fileExistsAtPath(heartbeat)) excludeFromBackup(heartbeat)
    return IosInstallFolder(noBackup, existedBefore).also(::settleStores)
}

private fun settleStores(folder: IosInstallFolder) {
    folder.fireLog.all()
    folder.reminderPlan.all()
}

internal fun cachesDirectory(): String =
    NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).first() as String

private const val TAG = "IosInstallFolder"
