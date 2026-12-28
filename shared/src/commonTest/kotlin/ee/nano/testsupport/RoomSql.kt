package ee.nano.testsupport

import androidx.room3.RoomDatabase
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLITE_DATA_INTEGER
import androidx.sqlite.SQLITE_DATA_NULL
import androidx.sqlite.SQLiteStatement
import ee.nano.data.local.bindAll

class RoomSql(private val db: RoomDatabase) {
    suspend fun version(): Int = (rows("PRAGMA user_version").single().single() as Long).toInt()

    suspend fun rows(sql: String, vararg args: Any?): List<List<Any?>> =
        db.useReaderConnection { connection ->
            connection.usePrepared(sql) { statement ->
                statement.bindAll(args)
                check(statement.getColumnCount() > 0) { "not a row statement: $sql" }
                statement.allRows()
            }
        }

    suspend fun execSQL(sql: String, vararg args: Any?) {
        db.useWriterConnection { connection ->
            connection.usePrepared(sql) { statement ->
                statement.bindAll(args)
                var hasRow = statement.step()
                while (hasRow) hasRow = statement.step()
            }
        }
    }
}

fun SQLiteStatement.allRows(): List<List<Any?>> = buildList {
    while (step()) {
        add(
            (0 until getColumnCount()).map { i ->
                when (getColumnType(i)) {
                    SQLITE_DATA_NULL -> null
                    SQLITE_DATA_INTEGER -> getLong(i)
                    else -> getText(i)
                }
            }
        )
    }
}
