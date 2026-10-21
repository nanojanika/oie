package ee.nano.testsupport

import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteDriver
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.IosDatabaseBuilderFactory
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory

actual abstract class PlatformDatabaseTest actual constructor()

actual fun testDatabasePath(name: String): String {
    val path = databaseFile(name)
    listOf("", "-journal", "-wal", "-shm", ".lck").forEach { suffix -> deleteFile(path + suffix) }
    return path
}

actual fun testDatabaseBuilder(name: String): RoomDatabase.Builder<DiaryDatabase> = testFactory().builder(name)

private fun databaseFile(name: String): String = NSTemporaryDirectory().trimEnd('/') + "/" + name

@OptIn(ExperimentalForeignApi::class)
private fun deleteFile(path: String) {
    NSFileManager.defaultManager.removeItemAtPath(path, error = null)
}

actual fun testDriver(): SQLiteDriver = testFactory().driver()

private fun testFactory() = IosDatabaseBuilderFactory(NSTemporaryDirectory().trimEnd('/'))
