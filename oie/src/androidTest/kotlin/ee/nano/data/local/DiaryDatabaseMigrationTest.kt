package ee.nano.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ee.nano.data.local.DiaryDatabase.Companion.MIGRATION_11_12
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DiaryDatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        DiaryDatabase::class.java
    )

    @Test
    fun migration11To12_preservesEveryRowAndStampsTallinn() {
        helper.createDatabase(TEST_DB, 11).apply {
            execSQL(
                "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at, target_uid) " +
                    "VALUES (1, '2026-04-11', 'HOURLY', 9, 7, 'birch week', 1700000000000, 'child-uid')"
            )
            execSQL(
                "INSERT INTO quick_marks (id, date, time_slot, hour, icon, created_at, target_uid) " +
                    "VALUES (1, '2026-04-12', 'FULL_DAY', NULL, '🤧', 1700000001000, NULL)"
            )
            execSQL(
                "INSERT INTO symptom_marks (id, date, notes, created_at, target_uid) " +
                    "VALUES (1, '2026-04-13', 'rough day', 1700000002000, NULL)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 12, true, MIGRATION_11_12)

        db.query("SELECT * FROM diary_entries").use { c ->
            assertEquals("diary_entries lost rows in the migration", 1, c.count)
            c.moveToFirst()
            assertEquals("2026-04-11", c.getString(c.getColumnIndexOrThrow("date")))
            assertEquals("HOURLY", c.getString(c.getColumnIndexOrThrow("time_slot")))
            assertEquals(9, c.getInt(c.getColumnIndexOrThrow("hour")))
            assertEquals(7, c.getInt(c.getColumnIndexOrThrow("overall_severity")))
            assertEquals("birch week", c.getString(c.getColumnIndexOrThrow("notes")))
            assertEquals(1700000000000L, c.getLong(c.getColumnIndexOrThrow("created_at")))
            assertEquals("child-uid", c.getString(c.getColumnIndexOrThrow("target_uid")))
            assertEquals(TALLINN, c.getInt(c.getColumnIndexOrThrow("station_id")))
        }

        db.query("SELECT * FROM quick_marks").use { c ->
            assertEquals("quick_marks lost rows in the migration", 1, c.count)
            c.moveToFirst()
            assertEquals("2026-04-12", c.getString(c.getColumnIndexOrThrow("date")))
            assertEquals("FULL_DAY", c.getString(c.getColumnIndexOrThrow("time_slot")))
            assertTrue(c.isNull(c.getColumnIndexOrThrow("hour")))
            assertEquals("🤧", c.getString(c.getColumnIndexOrThrow("icon")))
            assertEquals(1700000001000L, c.getLong(c.getColumnIndexOrThrow("created_at")))
            assertTrue(c.isNull(c.getColumnIndexOrThrow("target_uid")))
            assertEquals(TALLINN, c.getInt(c.getColumnIndexOrThrow("station_id")))
        }

        db.query("SELECT * FROM symptom_marks").use { c ->
            assertEquals("symptom_marks lost rows in the migration", 1, c.count)
            c.moveToFirst()
            assertEquals("2026-04-13", c.getString(c.getColumnIndexOrThrow("date")))
            assertEquals("rough day", c.getString(c.getColumnIndexOrThrow("notes")))
            assertEquals(1700000002000L, c.getLong(c.getColumnIndexOrThrow("created_at")))
            assertEquals(TALLINN, c.getInt(c.getColumnIndexOrThrow("station_id")))
        }
    }

    @Test
    fun migration11To12_keepsTheSymptomMarksUniqueIndex() {
        helper.createDatabase(TEST_DB, 11).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 12, true, MIGRATION_11_12)

        val uniqueOnDateAndUid = db.query("PRAGMA index_list('symptom_marks')").use { list ->
            generateSequence { if (list.moveToNext()) list else null }.any { row ->
                val name = row.getString(row.getColumnIndexOrThrow("name"))
                val unique = row.getInt(row.getColumnIndexOrThrow("unique")) == 1
                unique && db.query("PRAGMA index_info('$name')").use { info ->
                    generateSequence { if (info.moveToNext()) info else null }
                        .map { it.getString(it.getColumnIndexOrThrow("name")) }
                        .toSet() == setOf("date", "target_uid")
                }
            }
        }
        assertTrue("symptom_marks lost its unique (date, target_uid) index", uniqueOnDateAndUid)
    }

    @Test
    fun migration11To12_leavesMedicationTablesAlone() {
        helper.createDatabase(TEST_DB, 11).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 12, true, MIGRATION_11_12)

        listOf("medication_records", "medication_entries", "medication_taken_log").forEach { table ->
            db.query("PRAGMA table_info('$table')").use { c ->
                val columns = generateSequence { if (c.moveToNext()) c else null }
                    .map { it.getString(it.getColumnIndexOrThrow("name")) }
                    .toList()
                assertTrue(
                    "$table is gone after the migration — it must be left untouched",
                    columns.isNotEmpty()
                )
                assertTrue("$table must not gain station_id", "station_id" !in columns)
            }
        }
    }

    private companion object {
        const val TEST_DB = "migration-test-pollen_diary.db"
        const val TALLINN = 23
    }
}
