package ee.nano.data.local

import android.util.Log
import ee.nano.testsupport.RecordedLog
import ee.nano.testsupport.recordingAppLog
import org.junit.Assert.assertEquals
import org.junit.Test

class SqlQueryLogTest {

    private val sql = "SELECT * FROM diary_entries WHERE date = ? AND target_uid IS ?"

    @Test
    fun `a debug build logs the statement and how many values were bound, not the values`() {
        val lines = recordingAppLog(debug = true) { lines ->
            SqlQueryLog.onQuery(sql, listOf("2026-06-15", "Mari"))
            lines.toList()
        }

        assertEquals(listOf(RecordedLog(Log.DEBUG, SqlQueryLog.TAG, "$sql (2 bound)", null)), lines)
    }

    @Test
    fun `with the debug gate off nothing is logged`() {
        val lines = recordingAppLog(debug = false) { lines ->
            SqlQueryLog.onQuery(sql, listOf("2026-06-15"))
            lines.toList()
        }

        assertEquals(emptyList<RecordedLog>(), lines)
    }
}
