package ee.nano.data.local

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement

internal fun SQLiteConnection.execSQL(sql: String, bindArgs: Array<out Any?>) {
    prepare(sql).use { statement ->
        statement.bindAll(bindArgs)
        var hasRow = statement.step()
        while (hasRow) hasRow = statement.step()
    }
}

internal inline fun <T> SQLiteConnection.queryRows(
    sql: String,
    bindArgs: Array<out Any?> = emptyArray(),
    row: (SQLiteStatement) -> T,
): List<T> =
    prepare(sql).use { statement ->
        statement.bindAll(bindArgs)
        buildList { while (statement.step()) add(row(statement)) }
    }

internal fun SQLiteStatement.getTextOrNull(index: Int): String? = if (isNull(index)) null else getText(index)

internal fun SQLiteStatement.getIntOrNull(index: Int): Int? = if (isNull(index)) null else getInt(index)

internal fun SQLiteStatement.bindAll(args: Array<out Any?>) {
    args.forEachIndexed { i, value ->
        val index = i + 1
        when (value) {
            null -> bindNull(index)
            is ByteArray -> bindBlob(index, value)
            is Double -> bindDouble(index, value)
            is Float -> bindDouble(index, value.toDouble())
            is Long -> bindLong(index, value)
            is Int -> bindLong(index, value.toLong())
            is Short -> bindLong(index, value.toLong())
            is Byte -> bindLong(index, value.toLong())
            is Boolean -> bindLong(index, if (value) 1 else 0)
            else -> bindText(index, value.toString())
        }
    }
}
