package ee.nano.data.local

import androidx.room3.RoomDatabase
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.driver.SupportSQLiteConnection

abstract class SupportMigration(startVersion: Int, endVersion: Int) : Migration(startVersion, endVersion) {
    abstract fun migrate(db: SupportSQLiteDatabase)

    final override suspend fun migrate(connection: SQLiteConnection) = migrate(connection.supportDatabase())
}

abstract class SupportCallback : RoomDatabase.Callback() {
    open fun onCreate(db: SupportSQLiteDatabase) = Unit

    open fun onOpen(db: SupportSQLiteDatabase) = Unit

    final override suspend fun onCreate(connection: SQLiteConnection) = onCreate(connection.supportDatabase())

    final override suspend fun onOpen(connection: SQLiteConnection) = onOpen(connection.supportDatabase())
}

internal fun SQLiteConnection.supportDatabase(): SupportSQLiteDatabase = when (this) {
    is SupportSQLiteConnection -> db
    is SqlLoggingConnection -> delegate.supportDatabase()
    else -> throw UnsupportedOperationException(
        "The Room 2 migration code needs AndroidSQLiteDriver's connection, not ${this::class.qualifiedName}"
    )
}
