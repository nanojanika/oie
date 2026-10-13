package ee.nano.data.local

import android.app.Application
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import ee.nano.testsupport.RobolectricSdk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SQLiteConnectionSqlTest {

    @Test
    fun `values bind with the framework's storage classes`() {
        AndroidSQLiteDriver().open(":memory:").use { connection ->
            connection.execSQL("CREATE TABLE t (i INTEGER, v)")
            val values = arrayOf<Any?>(null, 7, 8L, 2.5, 1.5f, true, byteArrayOf(1, 2), "tekst", StringBuilder("muu"))
            values.forEachIndexed { i, value -> connection.execSQL("INSERT INTO t (i, v) VALUES (?, ?)", arrayOf<Any?>(i, value)) }

            val stored = connection.queryRows("SELECT typeof(v), quote(v) FROM t ORDER BY i") { it.getText(0) to it.getText(1) }

            assertEquals(
                listOf(
                    "null" to "NULL", "integer" to "7", "integer" to "8", "real" to "2.5", "real" to "1.5",
                    "integer" to "1", "blob" to "X'0102'", "text" to "'tekst'", "text" to "'muu'"
                ),
                stored
            )
        }
    }

    @Test
    fun `queryRows binds its arguments and reads NULL through the nullable getters`() {
        AndroidSQLiteDriver().open(":memory:").use { connection ->
            connection.execSQL("CREATE TABLE t (id INTEGER, name TEXT, severity INTEGER)")
            connection.execSQL("INSERT INTO t VALUES (?, ?, ?), (?, ?, ?)", arrayOf<Any?>(1, "a", 3, 2, null, null))

            val rows = connection.queryRows("SELECT id, name, severity FROM t WHERE id >= ? ORDER BY id", arrayOf<Any?>(1)) {
                Triple(it.getLong(0), it.getTextOrNull(1), it.getIntOrNull(2))
            }

            assertEquals(listOf(Triple(1L, "a", 3), Triple(2L, null, null)), rows)
        }
    }

    @Test
    fun `execSQL steps a row statement to its end`() {
        AndroidSQLiteDriver().open(":memory:").use { connection ->
            connection.execSQL("CREATE TABLE t (n INTEGER)")
            connection.execSQL("INSERT INTO t VALUES (1), (2), (3)")

            connection.execSQL("SELECT n FROM t WHERE n > ?", arrayOf<Any?>(0))
            connection.execSQL("PRAGMA user_version = 5", emptyArray())

            assertEquals(listOf(5L), connection.queryRows("PRAGMA user_version") { it.getLong(0) })
        }
    }
}
