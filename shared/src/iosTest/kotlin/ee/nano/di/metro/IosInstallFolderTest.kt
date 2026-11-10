package ee.nano.di.metro

import ee.nano.data.local.UserDefaultsStore
import ee.nano.data.local.isExcludedFromBackup
import ee.nano.notification.IosInstallReplanMarker
import ee.nano.sync.IosInstallRecord
import ee.nano.data.local.iosNoBackupDirectory
import ee.nano.notification.InstallReplanMarker
import ee.nano.sync.StoredInstallRecord
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosInstallFolderTest {

    private val base = "${NSTemporaryDirectory()}store-${Random.nextLong().toULong()}"
    private val caches = "$base/Caches"
    private val support = "$base/Support"
    private val suite = "ee.nano.test.store-${Random.nextLong().toULong()}"
    private val files = NSFileManager.defaultManager

    @AfterTest
    fun removeBase() {
        files.removeItemAtPath(base, error = null)
        NSUserDefaults(suiteName = suite).removePersistentDomainForName(suite)
    }

    private fun make(path: String) = files.createDirectoryAtPath(path, withIntermediateDirectories = true, attributes = null, error = null)

    private fun put(path: String, text: String) =
        NSString.create(string = text).writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)

    private fun text(path: String): String? = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)

    @Test
    fun `an upgrade moves the caches markers - keeps the install id - and counts as existing`() {
        make(caches)
        make(support)
        put("$caches/${StoredInstallRecord.ID_FILE}", "install-1")
        put("$caches/${InstallReplanMarker.FILE_NAME}", "")
        val noBackup = iosNoBackupDirectory(support)

        val folder = iosInstallFolder(noBackup, caches = caches, applicationSupport = support)

        assertTrue(folder.existedBefore)
        assertEquals("install-1", text(noBackup.file(StoredInstallRecord.ID_FILE)))
        assertTrue(files.fileExistsAtPath(noBackup.file(InstallReplanMarker.FILE_NAME)))
        assertFalse(files.fileExistsAtPath("$caches/${StoredInstallRecord.ID_FILE}"))
        assertEquals("install-1", IosInstallRecord(folder.noBackup.path).installId)
        assertTrue(IosInstallReplanMarker(folder.noBackup.path).isDone())
    }

    @Test
    fun `a marker already in the no-backup folder wins over an old caches copy`() {
        make(caches)
        val noBackup = iosNoBackupDirectory(support)
        put(noBackup.file(StoredInstallRecord.ID_FILE), "kept")
        put("$caches/${StoredInstallRecord.ID_FILE}", "old")

        assertTrue(iosInstallFolder(noBackup, caches = caches, applicationSupport = support).existedBefore)

        assertEquals("kept", text(noBackup.file(StoredInstallRecord.ID_FILE)))
        assertFalse(files.fileExistsAtPath("$caches/${StoredInstallRecord.ID_FILE}"))
    }

    @Test
    fun `a new or restored install has no marker and does not count as existing`() {
        make(caches)
        val noBackup = iosNoBackupDirectory(support)

        assertFalse(iosInstallFolder(noBackup, caches = caches, applicationSupport = support).existedBefore)
    }

    @Test
    fun `the heartbeat folder is excluded from backup when it is there`() {
        make(caches)
        val heartbeat = "$support/${IosInstallFolder.HEARTBEAT_FOLDER}"
        make(heartbeat)

        iosInstallFolder(iosNoBackupDirectory(support), caches = caches, applicationSupport = support)

        assertTrue(isExcludedFromBackup(heartbeat))
    }

    @Test
    fun `the file store adopts an existing install's suite and drops a restored one's`() {
        make(caches)
        val noBackup = iosNoBackupDirectory(support)
        UserDefaultsStore(suite).edit { putLong("owner|7", 1_761_000_000_000L) }

        val upgraded = IosInstallFolder(noBackup, existedBefore = true).keyValueStore(suite)
        assertEquals(1_761_000_000_000L, upgraded.getLong("owner|7", 0))
        assertEquals(emptyMap(), UserDefaultsStore(suite).all())
        assertTrue(files.fileExistsAtPath(noBackup.file("$suite.json")))

        files.removeItemAtPath(noBackup.file("$suite.json"), error = null)
        UserDefaultsStore(suite).edit { putLong("owner|7", 1L) }
        val restored = IosInstallFolder(noBackup, existedBefore = false).keyValueStore(suite)
        assertEquals(emptyMap(), restored.all())
        assertEquals(emptyMap(), UserDefaultsStore(suite).all())
    }
}
