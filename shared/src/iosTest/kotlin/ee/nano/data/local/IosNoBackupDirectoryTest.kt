package ee.nano.data.local

import ee.nano.sync.AccountDeletionMarker
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IosNoBackupDirectoryTest {

    private val base = "${NSTemporaryDirectory()}nobackup-${Random.nextLong().toULong()}"

    @OptIn(ExperimentalForeignApi::class)
    @AfterTest
    fun removeBase() {
        NSFileManager.defaultManager.removeItemAtPath(base, error = null)
    }

    @Test
    fun `the folder is made - excluded from backup and holds the marker`() {
        val directory = iosNoBackupDirectory(base)
        assertEquals("$base/no_backup", directory.path)
        assertTrue(NSFileManager.defaultManager.fileExistsAtPath(directory.path))
        assertTrue(isExcludedFromBackup(directory.path))

        val marker = AccountDeletionMarker(directory)
        marker.write(AccountDeletionMarker.Phase.LOCAL, "uid-1")
        assertEquals(AccountDeletionMarker.State(AccountDeletionMarker.Phase.LOCAL, "uid-1"), marker.read())
        assertFalse(NSFileManager.defaultManager.fileExistsAtPath(directory.file(AccountDeletionMarker.FILE_NAME) + ".tmp"))
        assertTrue(marker.clear())
        assertEquals(null, marker.read())
    }
}
