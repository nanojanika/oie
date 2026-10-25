package ee.nano.data.local

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

class IosDatabaseBuilderFactory(private val directory: String = documentDirectory()) : DatabaseBuilderFactory {

    override fun builder(name: String): RoomDatabase.Builder<DiaryDatabase> =
        Room.databaseBuilder<DiaryDatabase>(name = "$directory/$name")

    override fun driver(): SQLiteDriver = BundledSQLiteDriver()
}

internal fun iosDiaryDatabaseExists(directory: String = documentDirectory()): Boolean =
    NSFileManager.defaultManager.fileExistsAtPath("$directory/${DiaryDatabase.DATABASE_NAME}")

@OptIn(ExperimentalForeignApi::class)
private fun documentDirectory(): String {
    val documentDirectory = NSFileManager.defaultManager.URLForDirectory(
        directory = NSDocumentDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = false,
        error = null,
    )
    return requireNotNull(documentDirectory?.path) { "no Documents directory" }
}
