package ee.nano.data.local

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import ee.nano.util.AppLog

internal object SqlQueryLog {
    const val TAG = "RoomSql"

    fun onQuery(sqlQuery: String, boundCount: Int) {
        AppLog.d(TAG) { "$sqlQuery ($boundCount bound)" }
    }
}

internal class SqlLoggingDriver(private val delegate: SQLiteDriver) : SQLiteDriver {
    override val hasConnectionPool: Boolean get() = delegate.hasConnectionPool

    override fun open(fileName: String): SQLiteConnection = SqlLoggingConnection(delegate.open(fileName))
}

private class SqlLoggingConnection(private val delegate: SQLiteConnection) : SQLiteConnection by delegate {
    override fun prepare(sql: String): SQLiteStatement = SqlLoggingStatement(sql, delegate.prepare(sql))
}

private class SqlLoggingStatement(
    private val sql: String,
    delegate: SQLiteStatement,
) : BindCountingStatement(delegate) {
    private var logged = false

    override fun step(): Boolean {
        if (!logged) {
            logged = true
            SqlQueryLog.onQuery(sql, boundCount)
        }
        return delegate.step()
    }

    override fun reset() {
        logged = false
        delegate.reset()
    }
}

private open class BindCountingStatement(protected val delegate: SQLiteStatement) : SQLiteStatement by delegate {
    private val bound = mutableSetOf<Int>()

    val boundCount: Int get() = bound.size

    override fun bindBlob(index: Int, value: ByteArray) = delegate.bindBlob(index, value).also { bound += index }
    override fun bindDouble(index: Int, value: Double) = delegate.bindDouble(index, value).also { bound += index }
    override fun bindFloat(index: Int, value: Float) = delegate.bindFloat(index, value).also { bound += index }
    override fun bindLong(index: Int, value: Long) = delegate.bindLong(index, value).also { bound += index }
    override fun bindInt(index: Int, value: Int) = delegate.bindInt(index, value).also { bound += index }
    override fun bindBoolean(index: Int, value: Boolean) = delegate.bindBoolean(index, value).also { bound += index }
    override fun bindText(index: Int, value: String) = delegate.bindText(index, value).also { bound += index }
    override fun bindNull(index: Int) = delegate.bindNull(index).also { bound += index }

    override fun clearBindings() {
        bound.clear()
        delegate.clearBindings()
    }
}
