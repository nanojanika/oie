package ee.nano.data.local

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room3.migration.Migration
import androidx.room3.testing.MigrationTestHelper
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLITE_DATA_INTEGER
import androidx.sqlite.SQLITE_DATA_NULL
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.SyncState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import ee.nano.data.local.DiaryDatabase.Companion.MIGRATION_11_12
import ee.nano.data.local.DiaryDatabase.Companion.MIGRATION_12_13
import ee.nano.data.local.DiaryDatabase.Companion.MIGRATION_13_14
import ee.nano.data.local.DiaryDatabase.Companion.MIGRATION_14_15
import ee.nano.data.local.DiaryDatabase.Companion.MIGRATION_15_16
import ee.nano.data.local.DiaryDatabase.Companion.MIGRATION_16_17
import ee.nano.data.local.DiaryDatabase.Companion.MIGRATION_17_18
import ee.nano.data.local.DiaryDatabase.Companion.MIGRATION_18_19
import ee.nano.data.local.DiaryDatabase.Companion.MIGRATION_19_20
import ee.nano.data.local.DiaryDatabase.Companion.MIGRATION_20_21
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DiaryDatabaseMigrationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation,
        instrumentation.targetContext.getDatabasePath(TEST_DB),
        AndroidSQLiteDriver(),
        DiaryDatabase::class
    )

    @Test
    fun migration11To12_preservesEveryRowAndStampsTallinn() {
        createDatabase(11).apply {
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

        val db = runMigrationsAndValidate(12, MIGRATION_11_12)

        db.namedRows("SELECT * FROM diary_entries").let { rows ->
            assertEquals("diary_entries lost rows in the migration", 1, rows.size)
            val row = rows.single()
            assertEquals("2026-04-11", row["date"])
            assertEquals("HOURLY", row["time_slot"])
            assertEquals(9L, row["hour"])
            assertEquals(7L, row["overall_severity"])
            assertEquals("birch week", row["notes"])
            assertEquals(1700000000000L, row["created_at"])
            assertEquals("child-uid", row["target_uid"])
            assertEquals(TALLINN, row["station_id"])
        }

        db.namedRows("SELECT * FROM quick_marks").let { rows ->
            assertEquals("quick_marks lost rows in the migration", 1, rows.size)
            val row = rows.single()
            assertEquals("2026-04-12", row["date"])
            assertEquals("FULL_DAY", row["time_slot"])
            assertTrue(row.containsKey("hour") && row["hour"] == null)
            assertEquals("🤧", row["icon"])
            assertEquals(1700000001000L, row["created_at"])
            assertTrue(row.containsKey("target_uid") && row["target_uid"] == null)
            assertEquals(TALLINN, row["station_id"])
        }

        db.namedRows("SELECT * FROM symptom_marks").let { rows ->
            assertEquals("symptom_marks lost rows in the migration", 1, rows.size)
            val row = rows.single()
            assertEquals("2026-04-13", row["date"])
            assertEquals("rough day", row["notes"])
            assertEquals(1700000002000L, row["created_at"])
            assertEquals(TALLINN, row["station_id"])
        }
    }

    @Test
    fun migration11To12_keepsTheSymptomMarksUniqueIndex() {
        createDatabase(11).close()
        val db = runMigrationsAndValidate(12, MIGRATION_11_12)

        val uniqueOnDateAndUid = db.namedRows("PRAGMA index_list('symptom_marks')").any { row ->
            val name = row["name"] as String
            row["unique"] == 1L && db.namedRows("PRAGMA index_info('$name')").map { it["name"] }.toSet() == setOf("date", "target_uid")
        }
        assertTrue("symptom_marks lost its unique (date, target_uid) index", uniqueOnDateAndUid)
    }

    @Test
    fun migration11To12_leavesMedicationTablesAlone() {
        createDatabase(11).close()
        val db = runMigrationsAndValidate(12, MIGRATION_11_12)

        listOf("medication_records", "medication_entries", "medication_taken_log").forEach { table ->
            val columns = db.namedRows("PRAGMA table_info('$table')").map { it["name"] }
            assertTrue(
                "$table is gone after the migration — it must be left untouched",
                columns.isNotEmpty()
            )
            assertTrue("$table must not gain station_id", "station_id" !in columns)
        }
    }

    @Test
    fun migration12To13_collapsesDuplicateSelfMarksOntoTheEarliestAndKeepsEveryNote() {
        createDatabase(12).apply {
            recreateSymptomMarksIndexUnderLegacyName()
            execSQL(selfMark(id = 10, date = "2026-05-03", notes = "", createdAt = 1000))
            execSQL(selfMark(id = 11, date = "2026-05-03", notes = "itchy", createdAt = 2000))
            execSQL(selfMark(id = 12, date = "2026-05-03", notes = " later ", createdAt = 3000))
            execSQL(selfMark(id = 13, date = "2026-05-03", notes = "itchy", createdAt = 3500))
            execSQL(selfMark(id = 20, date = "2026-05-04", notes = "only one", createdAt = 4000))
            close()
        }

        val db = runMigrationsAndValidate(13, MIGRATION_12_13)

        db.rows("SELECT id, notes, created_at FROM symptom_marks WHERE date = '2026-05-03'").let { rows ->
            assertEquals("duplicate self marks must collapse to one row", 1, rows.size)
            assertEquals("the earliest recorded mark survives", 10L, rows[0][0])
            assertEquals("the survivor keeps every distinct note, oldest first", "itchy\nlater", rows[0][1])
            assertEquals(1000L, rows[0][2])
        }
        assertEquals(listOf(listOf("only one")), db.rows("SELECT notes FROM symptom_marks WHERE date = '2026-05-04'"))
    }

    @Test
    fun migration12To13_breaksACreatedAtTieByIdAndKeepsTheSurvivorsOwnNoteFirst() {
        createDatabase(12).apply {
            recreateSymptomMarksIndexUnderLegacyName()
            execSQL(selfMark(id = 7, date = "2026-05-03", notes = "second", createdAt = 1000))
            execSQL(selfMark(id = 5, date = "2026-05-03", notes = "first", createdAt = 1000))
            close()
        }

        val db = runMigrationsAndValidate(13, MIGRATION_12_13)

        db.rows("SELECT id, notes FROM symptom_marks").let { rows ->
            assertEquals(1, rows.size)
            assertEquals("equal created_at: the lower id survives", 5L, rows[0][0])
            assertEquals("first\nsecond", rows[0][1])
        }
    }

    @Test
    fun migration12To13_leavesLinkedPersonMarksAlone() {
        createDatabase(12).apply {
            execSQL(selfMark(id = 1, date = "2026-05-03", notes = "", createdAt = 1000))
            execSQL(
                "INSERT INTO symptom_marks (id, date, notes, created_at, target_uid, station_id) VALUES " +
                    "(2, '2026-05-03', 'a', 900, 'child-a', 23), (3, '2026-05-03', 'b', 800, 'child-b', 23)"
            )
            close()
        }

        val db = runMigrationsAndValidate(13, MIGRATION_12_13)

        assertEquals(
            listOf(listOf(1L, ""), listOf(2L, "a"), listOf(3L, "b")),
            db.rows("SELECT id, notes FROM symptom_marks ORDER BY id")
        )
    }

    @Test
    fun migration12To13_renamesTheLegacyIndexesToTheSchemaNames() {
        createDatabase(12).apply {
            recreateSymptomMarksIndexUnderLegacyName()
            execSQL("DROP INDEX IF EXISTS index_medication_taken_log_medication_entry_id_date")
            execSQL("CREATE UNIQUE INDEX index_medication_taken_log_entry_date ON medication_taken_log (medication_entry_id, date)")
            close()
        }

        val db = runMigrationsAndValidate(13, MIGRATION_12_13)

        val symptomIndexes = indexNames(db, "symptom_marks")
        assertTrue(symptomIndexes.toString(), "index_symptom_marks_date_target_uid" in symptomIndexes)
        assertTrue(symptomIndexes.toString(), "index_symptom_marks_date_uid" !in symptomIndexes)
        val takenIndexes = indexNames(db, "medication_taken_log")
        assertTrue(takenIndexes.toString(), "index_medication_taken_log_medication_entry_id_date" in takenIndexes)
        assertTrue(takenIndexes.toString(), "index_medication_taken_log_entry_date" !in takenIndexes)
    }

    @Test
    fun migration12To13_rejectsASecondSelfMarkOnADate() {
        createDatabase(12).close()
        val db = runMigrationsAndValidate(13, MIGRATION_12_13)

        db.execSQL(selfMark(id = 1, date = "2026-05-03", notes = "", createdAt = 1000))
        db.execSQL(
            "INSERT INTO symptom_marks (id, date, notes, created_at, target_uid, station_id) " +
                "VALUES (2, '2026-05-03', '', 1000, 'child-a', 23)"
        )
        try {
            db.execSQL(selfMark(id = 3, date = "2026-05-03", notes = "", createdAt = 2000))
            fail("a second self mark on one date must be rejected")
        } catch (expected: SQLiteConstraintException) {
        }
        db.execSQL(selfMark(id = 4, date = "2026-05-04", notes = "", createdAt = 2000))
        try {
            db.execSQL("UPDATE symptom_marks SET date = '2026-05-03' WHERE id = 4")
            fail("moving a self mark onto a date that already has one must be rejected")
        } catch (expected: SQLiteConstraintException) {
        }
        db.execSQL("UPDATE symptom_marks SET notes = 'edited', date = '2026-05-03' WHERE id = 1")
        db.execSQL(
            "INSERT OR REPLACE INTO symptom_marks (id, date, notes, created_at, target_uid, station_id) VALUES (1, '2026-05-03', 'again', 1000, NULL, 23)"
        )
        assertEquals(listOf(listOf(2L)), db.rows("SELECT COUNT(*) FROM symptom_marks WHERE target_uid IS NULL"))
    }

    @Test
    fun migration13To14_makesOffScaleFeelingsNotRatedAndKeepsOneToFive() {
        createDatabase(13).apply {
            execSQL(
                "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id) " +
                    "VALUES (1, '2026-05-03', 'FULL_DAY', NULL, 7, '', 1000, NULL, 23)"
            )
            execSQL("INSERT INTO symptom_records (id, name_et, icon, is_custom) VALUES (1, 'Aevastamine', '🤧', 0), (2, 'Nohu', '🤒', 0), (3, 'Köha', '🗣', 0)")
            execSQL("INSERT INTO diary_symptoms (diary_entry_id, symptom_id, severity) VALUES (1, 1, 7), (1, 2, 4), (1, 3, 0)")
            close()
        }

        val db = runMigrationsAndValidate(14, MIGRATION_13_14)

        assertEquals(
            listOf(listOf(1L, null), listOf(2L, 4L), listOf(3L, null)),
            db.rows("SELECT symptom_id, severity FROM diary_symptoms ORDER BY symptom_id")
        )
    }

    @Test
    fun migration14To15_collapsesOneDateOfOnePersonOntoTheEarliestEntry() {
        createDatabase(14).apply {
            execSQL("INSERT INTO symptom_records (id, name_et, icon, is_custom) VALUES (1, 'Aevastamine', '🤧', 0), (2, 'Nohu', '🤒', 0)")
            execSQL(entry(id = 1, targetUid = null, notes = "hommik", severity = 3, createdAt = 1000))
            execSQL(entry(id = 2, targetUid = null, notes = "õhtu", severity = 8, createdAt = 2000))
            execSQL(entry(id = 3, targetUid = "child-a", notes = "", severity = 5, createdAt = 500))
            execSQL(entry(id = 6, targetUid = "child-a", notes = "lapse", severity = 2, createdAt = 600))
            execSQL("INSERT INTO diary_symptoms (diary_entry_id, symptom_id, severity) VALUES (1, 1, 2), (2, 1, 4), (2, 2, NULL)")
            execSQL("INSERT INTO allergen_entries (id, diary_entry_id, name, category, severity) VALUES (1, 2, 'Kask', 'FOOD', 3)")
            close()
        }

        val db = runMigrationsAndValidate(15, MIGRATION_14_15)

        assertEquals(
            "one self entry remains",
            listOf(listOf(1L, "hommik\nõhtu", 8L)),
            db.rows("SELECT id, notes, overall_severity FROM diary_entries WHERE target_uid IS NULL")
        )
        assertEquals(
            listOf(listOf(1L, 1L, 4L), listOf(1L, 2L, null)),
            db.rows("SELECT diary_entry_id, symptom_id, severity FROM diary_symptoms ORDER BY symptom_id")
        )
        assertEquals(listOf(1L), db.rows("SELECT diary_entry_id FROM allergen_entries").map { it[0] })
        db.rows("SELECT kind, loser_id, survivor_id FROM pending_remote_cleanups ORDER BY id").let { rows ->
            assertEquals(listOf("DIARY_ENTRY", 2L, 1L), rows[0])
            assertEquals(listOf("DIARY_ENTRY", 6L, 3L), rows[1])
            assertEquals("RECONCILE_SELF_MARKS", rows[2][0])
        }
        assertEquals(
            "one child entry remains",
            listOf(listOf(3L, "lapse")),
            db.rows("SELECT id, notes FROM diary_entries WHERE target_uid = 'child-a'")
        )
        try {
            db.execSQL(entry(id = 4, targetUid = null, notes = "", severity = 5, createdAt = 3000))
            fail("a second self entry on one date must be rejected")
        } catch (expected: SQLiteConstraintException) {
        }
        try {
            db.execSQL(entry(id = 5, targetUid = "child-a", notes = "", severity = 5, createdAt = 3000))
            fail("a second entry of one person on one date must be rejected")
        } catch (expected: SQLiteConstraintException) {
        }
    }

    @Test
    fun migration15To16_keepsEveryUploadedRowAsSyncedStampedWithItsRecordingTime() {
        createDatabase(15).apply {
            execSQL(entry(id = 1, targetUid = null, notes = "kevad", severity = 3, createdAt = 1000))
            execSQL(
                "INSERT INTO quick_marks (id, date, time_slot, hour, icon, created_at, target_uid, station_id) VALUES (2, '2026-05-03', 'FULL_DAY', NULL, '💧', 2000, NULL, 23)"
            )
            execSQL(selfMark(id = 3, date = "2026-05-03", notes = "", createdAt = 3000))
            execSQL(
                "INSERT INTO medication_records (id, name, dosage, category, icon, is_custom, target_uid, created_at) VALUES (4, 'Oma', '', 'OTHER', '', 1, NULL, 4000)"
            )
            execSQL(
                "INSERT INTO medication_entries (id, medication_id, start_date, status, notes, created_at, reminder_enabled, " +
                    "reminder_interval_days, reminder_time, reminder_type, reminder_weekdays) VALUES (5, 4, '2026-05-01', 'ACTIVE', '', 5000, 0, 1, '08:00', 'DAYS', '')"
            )
            execSQL("INSERT INTO medication_taken_log (id, medication_entry_id, date, taken_at, taken_by_uid) VALUES (6, 5, '2026-05-02', 6000, NULL)")
            close()
        }

        val db = runMigrationsAndValidate(16, MIGRATION_15_16)

        listOf(
            "diary_entries" to (1L to 1000L), "quick_marks" to (2L to 2000L), "symptom_marks" to (3L to 3000L),
            "medication_records" to (4L to 4000L), "medication_entries" to (5L to 5000L), "medication_taken_log" to (6L to 6000L)
        ).forEach { (table, row) ->
            assertEquals(
                "$table: one row, SYNCED, updated_at = its recording time",
                listOf(listOf(row.first, "SYNCED", row.second)),
                db.rows("SELECT id, sync_state, updated_at FROM $table")
            )
        }
    }

    @Test
    fun migration16To17_addsTheFilterIndexesAndChangesNoRow() {
        createDatabase(16).apply {
            execSQL(
                "INSERT INTO quick_marks (id, date, time_slot, hour, icon, created_at, target_uid, station_id, sync_state, updated_at) VALUES (1, '2026-05-03', 'FULL_DAY', NULL, '💧', 1000, NULL, 23, 'PENDING', 1500)"
            )
            execSQL(
                "INSERT INTO quick_marks (id, date, time_slot, hour, icon, created_at, target_uid, station_id, sync_state, updated_at) VALUES (2, '2026-05-03', 'HOURLY', 14, '💧', 2000, 'child-a', 23, 'SYNCED', 2000)"
            )
            execSQL(
                "INSERT INTO medication_records (id, name, dosage, category, icon, is_custom, target_uid, created_at, sync_state, updated_at) VALUES (3, 'Oma', '', 'OTHER', '', 1, 'child-a', 3000, 'SYNCED', 3000)"
            )
            execSQL(
                "INSERT INTO medication_entries (id, medication_id, start_date, status, notes, created_at, reminder_enabled, reminder_interval_days, " +
                    "reminder_time, reminder_type, reminder_weekdays, target_uid, sync_state, updated_at) " +
                    "VALUES (4, 3, '2026-05-01', 'ACTIVE', '', 4000, 0, 1, '08:00', 'DAYS', '', 'child-a', 'PENDING', 4500)"
            )
            close()
        }

        val db = runMigrationsAndValidate(17, MIGRATION_16_17)

        assertTrue(indexNames(db, "quick_marks").contains("index_quick_marks_date_target_uid"))
        assertTrue(indexNames(db, "medication_entries").contains("index_medication_entries_target_uid"))
        assertEquals(listOf("date", "target_uid"), indexColumns(db, "index_quick_marks_date_target_uid"))
        assertEquals(listOf("target_uid"), indexColumns(db, "index_medication_entries_target_uid"))
        assertEquals(0L, indexIsUnique(db, "quick_marks", "index_quick_marks_date_target_uid"))
        assertEquals(0L, indexIsUnique(db, "medication_entries", "index_medication_entries_target_uid"))
        assertEquals(
            listOf(listOf(1L, "PENDING", 1500L), listOf(2L, "SYNCED", 2000L)),
            db.rows("SELECT id, sync_state, updated_at FROM quick_marks ORDER BY id")
        )
        assertEquals(
            listOf(listOf(4L, "child-a", "PENDING", 4500L)),
            db.rows("SELECT id, target_uid, sync_state, updated_at FROM medication_entries")
        )
        db.execSQL(
            "INSERT INTO quick_marks (date, time_slot, hour, icon, created_at, target_uid, station_id) VALUES ('2026-05-03', 'FULL_DAY', NULL, '🌈', 5000, 'child-a', 23)"
        )
    }

    @Test
    fun migration17To18_addsAnEmptyAuthorToMarksEntriesAndCoursesAndKeepsEveryRow() {
        createDatabase(17).apply {
            execSQL(
                "INSERT INTO symptom_marks (id, date, notes, created_at, target_uid, station_id, sync_state, updated_at) VALUES (1, '2026-05-03', 'halb', 1000, NULL, 23, 'PENDING', 1500)"
            )
            execSQL(
                "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id, sync_state, updated_at) " +
                    "VALUES (2, '2026-05-01', 'FULL_DAY', NULL, 4, 'kevad', 2000, 'child-a', 6, 'SYNCED', 2000)"
            )
            execSQL(
                "INSERT INTO medication_records (id, name, dosage, category, icon, is_custom, target_uid, created_at, sync_state, updated_at) VALUES (3, 'Oma', '', 'OTHER', '', 1, 'child-a', 3000, 'SYNCED', 3000)"
            )
            execSQL(
                "INSERT INTO medication_entries (id, medication_id, start_date, status, notes, created_at, reminder_enabled, reminder_interval_days, " +
                    "reminder_time, reminder_type, reminder_weekdays, target_uid, sync_state, updated_at) " +
                    "VALUES (4, 3, '2026-05-01', 'ACTIVE', 'hommikul', 4000, 0, 1, '08:00', 'DAYS', '', 'child-a', 'PENDING', 4500)"
            )
            execSQL(
                "INSERT INTO medication_taken_log (id, medication_entry_id, date, taken_at, taken_by_uid, sync_state, updated_at) VALUES (5, 4, '2026-05-02', 5000, 'parent-uid', 'SYNCED', 5000)"
            )
            close()
        }

        val db = runMigrationsAndValidate(18, MIGRATION_17_18)

        assertEquals(
            listOf(listOf(1L, "2026-05-03", "halb", "PENDING", 1500L, null)),
            db.rows("SELECT id, date, notes, sync_state, updated_at, author_uid FROM symptom_marks")
        )
        assertEquals(
            listOf(listOf(2L, "2026-05-01", "kevad", "child-a", 6L, null)),
            db.rows("SELECT id, date, notes, target_uid, station_id, author_uid FROM diary_entries")
        )
        assertEquals(
            listOf(listOf(4L, 3L, "hommikul", "child-a", "PENDING", 4500L, null)),
            db.rows("SELECT id, medication_id, notes, target_uid, sync_state, updated_at, author_uid FROM medication_entries")
        )
        assertEquals(listOf(listOf(5L, "parent-uid")), db.rows("SELECT id, taken_by_uid FROM medication_taken_log"))
        db.execSQL("UPDATE diary_entries SET author_uid = 'parent-uid' WHERE id = 2")
        assertEquals(listOf(listOf("parent-uid")), db.rows("SELECT author_uid FROM diary_entries WHERE id = 2"))
    }

    @Test
    fun migration18To19_addsAnEmptyMeasuredPollenTableAndKeepsEveryRow() {
        createDatabase(18).apply {
            execSQL(
                "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id, sync_state, updated_at, author_uid) " +
                    "VALUES (1, '2026-05-01', 'FULL_DAY', NULL, 4, 'kevad', 1000, NULL, 23, 'SYNCED', 1000, NULL)"
            )
            close()
        }

        val db = runMigrationsAndValidate(19, MIGRATION_18_19)

        assertEquals(emptyList<List<Any?>>(), db.rows("SELECT * FROM measured_pollen"))
        assertEquals(listOf(listOf(1L, "kevad")), db.rows("SELECT id, notes FROM diary_entries"))
        db.execSQL("INSERT INTO measured_pollen VALUES (23, 44, '2026-05-01', '2026-05-01 01:00:00', '3', NULL, 1000)")
        db.execSQL("INSERT OR REPLACE INTO measured_pollen VALUES (23, 44, '2026-05-01', '2026-05-01 01:00:00', '7', 12, 2000)")
        assertEquals(listOf(listOf("7", 12L)), db.rows("SELECT value, remote_id FROM measured_pollen"))
    }

    @Test
    fun migration19To20_keepsEveryDayMarkMarked() {
        createDatabase(19).apply {
            execSQL(
                "INSERT INTO symptom_marks (id, date, notes, created_at, target_uid, station_id, sync_state, updated_at, author_uid) " +
                    "VALUES (7, '2026-05-03', 'halb', 3000, NULL, 23, 'SYNCED', 3500, NULL)"
            )
            close()
        }

        val db = runMigrationsAndValidate(20, MIGRATION_19_20)

        assertEquals(listOf(listOf(7L, "halb", 1L)), db.rows("SELECT id, notes, marked FROM symptom_marks"))
    }

    @Test
    fun migration20To21_dropsTheRetiredTablesAndTheirUnsentDeletionsOnly() {
        createDatabase(20).apply {
            execSQL(
                "INSERT INTO quick_marks (id, date, time_slot, hour, icon, created_at, target_uid, station_id, sync_state, updated_at) VALUES (1, '2026-05-03', 'FULL_DAY', NULL, '💧', 1000, NULL, 23, 'PENDING', 1500)"
            )
            execSQL("INSERT INTO custom_icons (id, icon) VALUES (1, '🌼')")
            execSQL(
                "INSERT INTO symptom_marks (id, date, notes, created_at, target_uid, station_id, sync_state, updated_at, author_uid, marked) " +
                    "VALUES (7, '2026-05-03', 'halb', 3000, NULL, 23, 'SYNCED', 3500, NULL, 1)"
            )
            execSQL(
                "INSERT INTO pending_remote_cleanups (id, kind, loser_id, survivor_id, target_uid) VALUES (1, 'DELETE_QUICK_MARK', 4, 0, NULL), (2, 'DELETE_SYMPTOM_MARK', 5, 0, 'child-a')"
            )
            close()
        }

        val db = runMigrationsAndValidate(21, MIGRATION_20_21)

        assertEquals(listOf(listOf(7L, "halb", 1L)), db.rows("SELECT id, notes, marked FROM symptom_marks"))
        assertEquals(
            listOf(listOf(2L, "DELETE_SYMPTOM_MARK", 5L, "child-a")),
            db.rows("SELECT id, kind, loser_id, target_uid FROM pending_remote_cleanups")
        )
    }

    @Test
    fun schema17File_opensThroughTheProductionRoom3BuilderAt21WithItsRows() {
        createDatabase(17).apply {
            execSQL("INSERT INTO symptom_records (id, name_et, icon, is_custom) VALUES (1, 'Aevastamine', '🤧', 0)")
            execSQL(
                "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id, sync_state, updated_at) " +
                    "VALUES (1, '2026-05-01', 'FULL_DAY', NULL, 4, 'kevad', 1000, NULL, 6, 'PENDING', 1500)"
            )
            execSQL("INSERT INTO diary_symptoms (diary_entry_id, symptom_id, severity) VALUES (1, 1, NULL)")
            execSQL(
                "INSERT INTO quick_marks (id, date, time_slot, hour, icon, created_at, target_uid, station_id, sync_state, updated_at) " +
                    "VALUES (1, '2026-05-02', 'FULL_DAY', NULL, '🤧', 2000, 'child-uid', 23, 'SYNCED', 2000)"
            )
            close()
        }
        val context = instrumentation.targetContext
        val db = productionDatabase(context)
        try {
            runBlocking {
                val dao = db.diaryDao()
                assertEquals(
                    DiaryEntry(
                        id = 1,
                        date = "2026-05-01",
                        overallSeverity = 4,
                        notes = "kevad",
                        createdAt = 1000,
                        stationId = 6,
                        syncState = SyncState.PENDING,
                        updatedAt = 1500
                    ),
                    dao.getEntryById(1)
                )
                assertEquals(listOf(DiarySymptom(1, 1, null)), dao.getDiarySymptomsForEntry(1))
                assertEquals("the outbox still sees the pending entry", 1, dao.observePendingOutboxCount().first())
            }
            assertEquals(listOf(listOf(21L)), db.roomRows("PRAGMA user_version"))
            assertEquals(listOf(listOf(IDENTITY_21)), db.roomRows("SELECT identity_hash FROM room_master_table"))
            try {
                runBlocking {
                    db.useWriterConnection { connection ->
                        connection.usePrepared(
                            "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id) " +
                                "VALUES (2, '2026-05-01', 'FULL_DAY', NULL, 3, 'second', 3000, NULL, 23)"
                        ) { it.step() }
                    }
                }
                fail("a second self entry on 2026-05-01 must abort")
            } catch (expected: SQLiteConstraintException) {
                assertTrue(expected.message.orEmpty(), expected.message.orEmpty().contains(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE))
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun room2WrittenFile_opensOnTheDeviceUnderRoom3WithEveryRow() {
        val context = instrumentation.targetContext
        context.deleteDatabase(TEST_DB)
        val file = context.getDatabasePath(TEST_DB)
        file.parentFile?.mkdirs()
        instrumentation.context.assets.open("pollen_diary.db").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        val db = productionDatabase(context)
        try {
            runBlocking {
                val dao = db.diaryDao()
                assertEquals("kevad '26", dao.getEntryById(1)?.notes)
                assertEquals(listOf(DiarySymptom(2, 2, 5)), dao.getDiarySymptomsForEntry(2))
                assertEquals(3, dao.observePendingOutboxCount().first())
                assertEquals(16, dao.getAllSymptomsOnce().size)
            }
            assertEquals(listOf(listOf(21L)), db.roomRows("PRAGMA user_version"))
            assertEquals(4, db.roomRows("SELECT name FROM sqlite_master WHERE type = 'trigger'").size)
            assertEquals(listOf(listOf("ok")), db.roomRows("PRAGMA integrity_check"))
        } finally {
            db.close()
            context.deleteDatabase(TEST_DB)
        }
    }

    @Test
    fun droppedTablesCheck_failsOnATableTheSchemaDoesNotKnow() {
        createDatabase(17).apply {
            execSQL("CREATE TABLE leftover (id INTEGER PRIMARY KEY)")
            close()
        }
        try {
            runMigrationsAndValidate(17)
        } catch (expected: AssertionError) {
            assertTrue(expected.message.orEmpty(), expected.message.orEmpty().contains("leftover"))
            return
        }
        fail("a table the schema does not know must fail the check")
    }

    private fun productionDatabase(context: Context): DiaryDatabase {
        val factory = AndroidDatabaseBuilderFactory(context)
        return DiaryDatabase.buildDatabase(factory.builder(TEST_DB), SqlLoggingDriver(factory.driver()))
    }

    private fun createDatabase(version: Int): SQLiteConnection {
        instrumentation.targetContext.deleteDatabase(TEST_DB)
        return runBlocking { helper.createDatabase(version) }
    }

    private fun runMigrationsAndValidate(version: Int, vararg migrations: Migration): SQLiteConnection {
        val db = runBlocking { helper.runMigrationsAndValidate(version, migrations.toList()) }
        val tables = db.rows("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata'")
            .map { it.single() as String }.toSet()
        assertEquals("tables after migrating to $version", schemaTables(version), tables)
        return db
    }

    private fun schemaTables(version: Int): Set<String> {
        val json = instrumentation.context.assets.open("${DiaryDatabase::class.qualifiedName}/$version.json")
            .bufferedReader().use { it.readText() }
        val entities = JSONObject(json).getJSONObject("database").getJSONArray("entities")
        return (0 until entities.length()).map { entities.getJSONObject(it).getString("tableName") }.toSet() + ROOM_MASTER
    }

    private fun entry(id: Long, targetUid: String?, notes: String, severity: Int, createdAt: Long) =
        "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id) " +
            "VALUES ($id, '2026-05-03', 'FULL_DAY', NULL, $severity, '$notes', $createdAt, ${targetUid?.let { "'$it'" } ?: "NULL"}, 23)"

    private fun SQLiteConnection.recreateSymptomMarksIndexUnderLegacyName() {
        execSQL("DROP INDEX IF EXISTS index_symptom_marks_date_target_uid")
        execSQL("CREATE UNIQUE INDEX index_symptom_marks_date_uid ON symptom_marks (date, target_uid)")
    }

    private fun selfMark(id: Long, date: String, notes: String, createdAt: Long) =
        "INSERT INTO symptom_marks (id, date, notes, created_at, target_uid, station_id) " +
            "VALUES ($id, '$date', '$notes', $createdAt, NULL, 23)"

    private fun indexNames(db: SQLiteConnection, table: String): Set<String> =
        db.namedRows("PRAGMA index_list('$table')").map { it["name"] as String }.toSet()

    private fun indexColumns(db: SQLiteConnection, index: String): List<String> =
        db.namedRows("PRAGMA index_info('$index')").sortedBy { it["seqno"] as Long }.map { it["name"] as String }

    private fun indexIsUnique(db: SQLiteConnection, table: String, index: String): Long =
        db.namedRows("PRAGMA index_list('$table')").first { it["name"] == index }["unique"] as Long

    private fun SQLiteConnection.rows(sql: String): List<List<Any?>> =
        prepare(sql).use { statement -> statement.allRows().map { row -> row.map { it.second } } }

    private fun SQLiteConnection.namedRows(sql: String): List<Map<String, Any?>> =
        prepare(sql).use { statement -> statement.allRows().map { it.toMap() } }

    private fun DiaryDatabase.roomRows(sql: String): List<List<Any?>> =
        runBlocking { useReaderConnection { connection -> connection.usePrepared(sql) { s -> s.allRows().map { row -> row.map { it.second } } } } }

    private fun SQLiteStatement.allRows(): List<List<Pair<String, Any?>>> = buildList {
        while (step()) {
            add(
                (0 until getColumnCount()).map { i ->
                    getColumnName(i) to when (getColumnType(i)) {
                        SQLITE_DATA_NULL -> null
                        SQLITE_DATA_INTEGER -> getLong(i)
                        else -> getText(i)
                    }
                }
            )
        }
    }

    private companion object {
        const val TEST_DB = "migration-test-pollen_diary.db"
        const val IDENTITY_21 = "1ec3df7e480f345e5a2487962d1a0278"
        const val TALLINN = 23L
        const val ROOM_MASTER = "room_master_table"
    }
}
