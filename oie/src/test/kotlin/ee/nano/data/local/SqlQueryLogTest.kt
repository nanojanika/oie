package ee.nano.data.local

import android.app.Application
import android.util.Log
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import ee.nano.testsupport.RecordedLog
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.recordingAppLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SqlQueryLogTest {

    private val sql = "SELECT * FROM diary_entries WHERE date = ? AND target_uid IS ?"

    @Test
    fun `a debug build logs the statement and how many values were bound, not the values`() {
        val lines = recordingAppLog(debug = true) { lines ->
            SqlQueryLog.onQuery(sql, 2)
            lines.toList()
        }

        assertEquals(listOf(RecordedLog(Log.DEBUG, SqlQueryLog.TAG, "$sql (2 bound)", null)), lines)
    }

    @Test
    fun `with the debug gate off nothing is logged`() {
        val lines = recordingAppLog(debug = false) { lines ->
            SqlQueryLog.onQuery(sql, 1)
            lines.toList()
        }

        assertEquals(emptyList<RecordedLog>(), lines)
    }

    @Test
    fun `the logging driver logs each execution once with its bound count and never a value`() {
        val lines = recordingAppLog(debug = true) { lines ->
            openLogged().use { connection ->
                connection.execSQL("CREATE TABLE t (a TEXT, b INTEGER)")
                connection.prepare("INSERT INTO t (a, b) VALUES (?, ?)").use { insert ->
                    insert.bindText(1, "Mari's note")
                    insert.bindInt(2, 7)
                    insert.step()
                    insert.reset()
                    insert.bindText(1, "second")
                    insert.bindBoolean(2, true)
                    insert.step()
                }
                connection.prepare("SELECT a FROM t WHERE b IS NOT ?").use { select ->
                    select.bindNull(1)
                    var rows = 0
                    while (select.step()) rows++
                    assertEquals(2, rows)
                }
                connection.prepare("SELECT a FROM t WHERE rowid = ?").use { select ->
                    select.bindLong(1, 1)
                    select.bindFloat(1, 1f)
                    select.step()
                }
            }
            lines.map { it.message }
        }

        assertEquals(
            listOf(
                "CREATE TABLE t (a TEXT, b INTEGER) (0 bound)",
                "INSERT INTO t (a, b) VALUES (?, ?) (2 bound)",
                "INSERT INTO t (a, b) VALUES (?, ?) (2 bound)",
                "SELECT a FROM t WHERE b IS NOT ? (1 bound)",
                "SELECT a FROM t WHERE rowid = ? (1 bound)",
            ),
            lines
        )
        assertTrue(lines.none { "Mari" in it || "second" in it })
    }

    @Test
    fun `cleared bindings are not counted and the driver keeps the delegate's connection pool`() {
        val delegate = AndroidSQLiteDriver()
        assertEquals(delegate.hasConnectionPool, SqlLoggingDriver(delegate).hasConnectionPool)
        val lines = recordingAppLog(debug = true) { lines ->
            openLogged().use { connection ->
                connection.prepare("SELECT ?").use { select ->
                    select.bindDouble(1, 1.5)
                    select.clearBindings()
                    select.step()
                }
            }
            lines.map { it.message }
        }

        assertEquals(listOf("SELECT ? (0 bound)"), lines)
    }

    @Test
    fun `the Room 2 code reaches the framework database behind the logging connection, and only on the Android driver`() {
        val plain = AndroidSQLiteDriver().open(":memory:")
        val logged = SqlLoggingDriver(AndroidSQLiteDriver()).open(":memory:")
        plain.use { assertSame((plain as androidx.sqlite.driver.SupportSQLiteConnection).db, plain.supportDatabase()) }
        logged.use {
            val db = logged.supportDatabase()
            db.execSQL("CREATE TABLE t (a INTEGER)")
            db.execSQL("INSERT INTO t VALUES (?)", arrayOf<Any>(4))
            db.query("SELECT a FROM t").use { c -> c.moveToFirst(); assertEquals(4, c.getInt(0)) }
        }
        val other = object : SQLiteConnection {
            override fun prepare(sql: String) = error("not used")
            override fun close() = Unit
        }
        assertThrows(UnsupportedOperationException::class.java) { other.supportDatabase() }
        assertThrows(UnsupportedOperationException::class.java) { SqlLoggingConnection(other).supportDatabase() }
    }

    private fun openLogged(driver: SQLiteDriver = SqlLoggingDriver(AndroidSQLiteDriver())): SQLiteConnection =
        driver.open(":memory:")
}
