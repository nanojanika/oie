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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
    fun `migration and callback statements reach the debug log with their bound count`() {
        var setUp = 0
        val lines = recordingAppLog(debug = true) { recorded ->
            openLogged().use { connection ->
                connection.execSQL("CREATE TABLE quick_marks (date TEXT, target_uid TEXT)")
                connection.execSQL("CREATE TABLE medication_entries (target_uid TEXT)")
                connection.execSQL("CREATE TABLE symptom_marks (id INTEGER PRIMARY KEY, date TEXT, target_uid TEXT)")
                connection.execSQL("CREATE TABLE diary_entries (id INTEGER PRIMARY KEY, date TEXT, target_uid TEXT)")
                setUp = recorded.size
                runBlocking {
                    DiaryDatabase.MIGRATION_16_17.migrate(connection)
                    DiaryDatabase.Companion.PrepopulateCallback().onOpen(connection)
                }
                connection.execSQL("INSERT INTO diary_entries (date, target_uid) VALUES (?, ?)", arrayOf<Any?>("2026-05-01", null))
            }
            recorded.drop(setUp).map { it.message }
        }

        assertTrue(lines.toString(), lines.any { it.startsWith("CREATE INDEX IF NOT EXISTS `index_quick_marks_date_target_uid`") && it.endsWith("(0 bound)") })
        assertTrue(lines.toString(), lines.any { it.startsWith("CREATE INDEX IF NOT EXISTS `index_medication_entries_target_uid`") })
        assertTrue(lines.toString(), "DROP TRIGGER IF EXISTS symptom_marks_one_self_mark_per_date_insert (0 bound)" in lines)
        assertEquals(lines.toString(), 4, lines.count { it.startsWith("CREATE TRIGGER IF NOT EXISTS ") })
        assertEquals("INSERT INTO diary_entries (date, target_uid) VALUES (?, ?) (2 bound)", lines.last())
        assertTrue(lines.none { "2026-05-01" in it })
    }

    private fun openLogged(driver: SQLiteDriver = SqlLoggingDriver(AndroidSQLiteDriver())): SQLiteConnection =
        driver.open(":memory:")
}
