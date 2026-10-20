package ee.nano.testsupport

import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteDriver
import ee.nano.data.local.DiaryDatabase

expect abstract class PlatformDatabaseTest()

expect fun testDatabasePath(name: String): String

expect fun testDatabaseBuilder(name: String): RoomDatabase.Builder<DiaryDatabase>

expect fun testDriver(): SQLiteDriver
