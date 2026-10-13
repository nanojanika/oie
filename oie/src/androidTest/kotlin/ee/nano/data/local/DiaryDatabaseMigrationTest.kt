package ee.nano.data.local

import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room3.support.getSupportWrapper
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DiaryDatabaseMigrationTest {

    @get:Rule
    val helper = SupportMigrationTestHelper(TEST_DB)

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

    @Test
    fun migration12To13_collapsesDuplicateSelfMarksOntoTheEarliestAndKeepsEveryNote() {
        helper.createDatabase(TEST_DB, 12).apply {
            recreateSymptomMarksIndexUnderLegacyName()
            execSQL(selfMark(id = 10, date = "2026-05-03", notes = "", createdAt = 1000))
            execSQL(selfMark(id = 11, date = "2026-05-03", notes = "itchy", createdAt = 2000))
            execSQL(selfMark(id = 12, date = "2026-05-03", notes = " later ", createdAt = 3000))
            execSQL(selfMark(id = 13, date = "2026-05-03", notes = "itchy", createdAt = 3500))
            execSQL(selfMark(id = 20, date = "2026-05-04", notes = "only one", createdAt = 4000))
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 13, true, MIGRATION_12_13)

        db.query("SELECT id, notes, created_at FROM symptom_marks WHERE date = '2026-05-03'").use { c ->
            assertEquals("duplicate self marks must collapse to one row", 1, c.count)
            c.moveToFirst()
            assertEquals("the earliest recorded mark survives", 10L, c.getLong(0))
            assertEquals("the survivor keeps every distinct note, oldest first", "itchy\nlater", c.getString(1))
            assertEquals(1000L, c.getLong(2))
        }
        db.query("SELECT notes FROM symptom_marks WHERE date = '2026-05-04'").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals("only one", c.getString(0))
        }
    }

    @Test
    fun migration12To13_breaksACreatedAtTieByIdAndKeepsTheSurvivorsOwnNoteFirst() {
        helper.createDatabase(TEST_DB, 12).apply {
            recreateSymptomMarksIndexUnderLegacyName()
            execSQL(selfMark(id = 7, date = "2026-05-03", notes = "second", createdAt = 1000))
            execSQL(selfMark(id = 5, date = "2026-05-03", notes = "first", createdAt = 1000))
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 13, true, MIGRATION_12_13)

        db.query("SELECT id, notes FROM symptom_marks").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals("equal created_at: the lower id survives", 5L, c.getLong(0))
            assertEquals("first\nsecond", c.getString(1))
        }
    }

    @Test
    fun migration12To13_leavesLinkedPersonMarksAlone() {
        helper.createDatabase(TEST_DB, 12).apply {
            execSQL(selfMark(id = 1, date = "2026-05-03", notes = "", createdAt = 1000))
            execSQL(
                "INSERT INTO symptom_marks (id, date, notes, created_at, target_uid, station_id) VALUES " +
                    "(2, '2026-05-03', 'a', 900, 'child-a', 23), (3, '2026-05-03', 'b', 800, 'child-b', 23)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 13, true, MIGRATION_12_13)

        db.query("SELECT id, notes FROM symptom_marks ORDER BY id").use { c ->
            val rows = generateSequence { if (c.moveToNext()) c.getLong(0) to c.getString(1) else null }.toList()
            assertEquals(listOf(1L to "", 2L to "a", 3L to "b"), rows)
        }
    }

    @Test
    fun migration12To13_renamesTheLegacyIndexesToTheSchemaNames() {
        helper.createDatabase(TEST_DB, 12).apply {
            recreateSymptomMarksIndexUnderLegacyName()
            execSQL("DROP INDEX IF EXISTS index_medication_taken_log_medication_entry_id_date")
            execSQL("CREATE UNIQUE INDEX index_medication_taken_log_entry_date ON medication_taken_log (medication_entry_id, date)")
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 13, true, MIGRATION_12_13)

        val symptomIndexes = indexNames(db, "symptom_marks")
        assertTrue(symptomIndexes.toString(), "index_symptom_marks_date_target_uid" in symptomIndexes)
        assertTrue(symptomIndexes.toString(), "index_symptom_marks_date_uid" !in symptomIndexes)
        val takenIndexes = indexNames(db, "medication_taken_log")
        assertTrue(takenIndexes.toString(), "index_medication_taken_log_medication_entry_id_date" in takenIndexes)
        assertTrue(takenIndexes.toString(), "index_medication_taken_log_entry_date" !in takenIndexes)
    }

    @Test
    fun migration12To13_rejectsASecondSelfMarkOnADate() {
        helper.createDatabase(TEST_DB, 12).close()
        val db = helper.runMigrationsAndValidate(TEST_DB, 13, true, MIGRATION_12_13)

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
        db.execSQL("INSERT OR REPLACE INTO symptom_marks (id, date, notes, created_at, target_uid, station_id) VALUES (1, '2026-05-03', 'again', 1000, NULL, 23)")
        db.query("SELECT COUNT(*) FROM symptom_marks WHERE target_uid IS NULL").use { c ->
            c.moveToFirst()
            assertEquals(2, c.getInt(0))
        }
    }

    @Test
    fun migration13To14_makesOffScaleFeelingsNotRatedAndKeepsOneToFive() {
        helper.createDatabase(TEST_DB, 13).apply {
            execSQL(
                "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id) " +
                    "VALUES (1, '2026-05-03', 'FULL_DAY', NULL, 7, '', 1000, NULL, 23)"
            )
            execSQL("INSERT INTO symptom_records (id, name_et, icon, is_custom) VALUES (1, 'Aevastamine', '🤧', 0), (2, 'Nohu', '🤒', 0), (3, 'Köha', '🗣', 0)")
            execSQL("INSERT INTO diary_symptoms (diary_entry_id, symptom_id, severity) VALUES (1, 1, 7), (1, 2, 4), (1, 3, 0)")
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 14, true, MIGRATION_13_14)

        db.query("SELECT symptom_id, severity FROM diary_symptoms ORDER BY symptom_id").use { c ->
            assertTrue(c.moveToNext())
            assertEquals(1L, c.getLong(0))
            assertTrue("the one-tap 7 becomes not rated", c.isNull(1))
            assertTrue(c.moveToNext())
            assertEquals(4, c.getInt(1))
            assertTrue(c.moveToNext())
            assertTrue("an off-scale 0 becomes not rated", c.isNull(1))
        }
    }

    @Test
    fun migration14To15_collapsesOneDateOfOnePersonOntoTheEarliestEntry() {
        helper.createDatabase(TEST_DB, 14).apply {
            execSQL("INSERT INTO symptom_records (id, name_et, icon, is_custom) VALUES (1, 'Aevastamine', '🤧', 0), (2, 'Nohu', '🤒', 0)")
            execSQL(entry(id = 1, targetUid = null, notes = "hommik", severity = 3, createdAt = 1000))
            execSQL(entry(id = 2, targetUid = null, notes = "õhtu", severity = 8, createdAt = 2000))
            execSQL(entry(id = 3, targetUid = "child-a", notes = "", severity = 5, createdAt = 500))
            execSQL(entry(id = 6, targetUid = "child-a", notes = "lapse", severity = 2, createdAt = 600))
            execSQL("INSERT INTO diary_symptoms (diary_entry_id, symptom_id, severity) VALUES (1, 1, 2), (2, 1, 4), (2, 2, NULL)")
            execSQL("INSERT INTO allergen_entries (id, diary_entry_id, name, category, severity) VALUES (1, 2, 'Kask', 'FOOD', 3)")
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 15, true, MIGRATION_14_15)

        db.query("SELECT id, notes, overall_severity FROM diary_entries WHERE target_uid IS NULL").use { c ->
            assertTrue(c.moveToNext())
            assertEquals(1L, c.getLong(0))
            assertEquals("hommik\nõhtu", c.getString(1))
            assertEquals(8, c.getInt(2))
            assertTrue("one self entry remains", !c.moveToNext())
        }
        db.query("SELECT diary_entry_id, symptom_id, severity FROM diary_symptoms ORDER BY symptom_id").use { c ->
            assertTrue(c.moveToNext())
            assertEquals(1L, c.getLong(0)); assertEquals(1L, c.getLong(1)); assertEquals(4, c.getInt(2))
            assertTrue(c.moveToNext())
            assertEquals(1L, c.getLong(0)); assertEquals(2L, c.getLong(1)); assertTrue(c.isNull(2))
        }
        db.query("SELECT diary_entry_id FROM allergen_entries").use { c ->
            assertTrue(c.moveToNext()); assertEquals(1L, c.getLong(0))
        }
        db.query("SELECT kind, loser_id, survivor_id FROM pending_remote_cleanups ORDER BY id").use { c ->
            assertTrue(c.moveToNext())
            assertEquals("DIARY_ENTRY", c.getString(0)); assertEquals(2L, c.getLong(1)); assertEquals(1L, c.getLong(2))
            assertTrue(c.moveToNext())
            assertEquals("DIARY_ENTRY", c.getString(0)); assertEquals(6L, c.getLong(1)); assertEquals(3L, c.getLong(2))
            assertTrue(c.moveToNext())
            assertEquals("RECONCILE_SELF_MARKS", c.getString(0))
        }
        db.query("SELECT id, notes FROM diary_entries WHERE target_uid = 'child-a'").use { c ->
            assertTrue(c.moveToNext())
            assertEquals(3L, c.getLong(0)); assertEquals("lapse", c.getString(1))
            assertTrue("one child entry remains", !c.moveToNext())
        }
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
        helper.createDatabase(TEST_DB, 15).apply {
            execSQL(entry(id = 1, targetUid = null, notes = "kevad", severity = 3, createdAt = 1000))
            execSQL("INSERT INTO quick_marks (id, date, time_slot, hour, icon, created_at, target_uid, station_id) VALUES (2, '2026-05-03', 'FULL_DAY', NULL, '💧', 2000, NULL, 23)")
            execSQL(selfMark(id = 3, date = "2026-05-03", notes = "", createdAt = 3000))
            execSQL("INSERT INTO medication_records (id, name, dosage, category, icon, is_custom, target_uid, created_at) VALUES (4, 'Oma', '', 'OTHER', '', 1, NULL, 4000)")
            execSQL(
                "INSERT INTO medication_entries (id, medication_id, start_date, status, notes, created_at, reminder_enabled, " +
                    "reminder_interval_days, reminder_time, reminder_type, reminder_weekdays) VALUES (5, 4, '2026-05-01', 'ACTIVE', '', 5000, 0, 1, '08:00', 'DAYS', '')"
            )
            execSQL("INSERT INTO medication_taken_log (id, medication_entry_id, date, taken_at, taken_by_uid) VALUES (6, 5, '2026-05-02', 6000, NULL)")
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 16, true, MIGRATION_15_16)

        listOf(
            "diary_entries" to (1L to 1000L), "quick_marks" to (2L to 2000L), "symptom_marks" to (3L to 3000L),
            "medication_records" to (4L to 4000L), "medication_entries" to (5L to 5000L), "medication_taken_log" to (6L to 6000L)
        ).forEach { (table, row) ->
            db.query("SELECT id, sync_state, updated_at FROM $table").use { c ->
                assertTrue("$table lost its row", c.moveToNext())
                assertEquals(row.first, c.getLong(0))
                assertEquals("SYNCED", c.getString(1))
                assertEquals("$table.updated_at", row.second, c.getLong(2))
                assertTrue("$table gained a row", !c.moveToNext())
            }
        }
    }

    @Test
    fun migration16To17_addsTheFilterIndexesAndChangesNoRow() {
        helper.createDatabase(TEST_DB, 16).apply {
            execSQL("INSERT INTO quick_marks (id, date, time_slot, hour, icon, created_at, target_uid, station_id, sync_state, updated_at) VALUES (1, '2026-05-03', 'FULL_DAY', NULL, '💧', 1000, NULL, 23, 'PENDING', 1500)")
            execSQL("INSERT INTO quick_marks (id, date, time_slot, hour, icon, created_at, target_uid, station_id, sync_state, updated_at) VALUES (2, '2026-05-03', 'HOURLY', 14, '💧', 2000, 'child-a', 23, 'SYNCED', 2000)")
            execSQL("INSERT INTO medication_records (id, name, dosage, category, icon, is_custom, target_uid, created_at, sync_state, updated_at) VALUES (3, 'Oma', '', 'OTHER', '', 1, 'child-a', 3000, 'SYNCED', 3000)")
            execSQL(
                "INSERT INTO medication_entries (id, medication_id, start_date, status, notes, created_at, reminder_enabled, reminder_interval_days, " +
                    "reminder_time, reminder_type, reminder_weekdays, target_uid, sync_state, updated_at) " +
                    "VALUES (4, 3, '2026-05-01', 'ACTIVE', '', 4000, 0, 1, '08:00', 'DAYS', '', 'child-a', 'PENDING', 4500)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 17, true, MIGRATION_16_17)

        assertTrue(indexNames(db, "quick_marks").contains("index_quick_marks_date_target_uid"))
        assertTrue(indexNames(db, "medication_entries").contains("index_medication_entries_target_uid"))
        assertEquals(listOf("date", "target_uid"), indexColumns(db, "index_quick_marks_date_target_uid"))
        assertEquals(listOf("target_uid"), indexColumns(db, "index_medication_entries_target_uid"))
        assertEquals(0, indexIsUnique(db, "quick_marks", "index_quick_marks_date_target_uid"))
        assertEquals(0, indexIsUnique(db, "medication_entries", "index_medication_entries_target_uid"))
        db.query("SELECT id, sync_state, updated_at FROM quick_marks ORDER BY id").use { c ->
            assertEquals(2, c.count)
            c.moveToFirst(); assertEquals(1L, c.getLong(0)); assertEquals("PENDING", c.getString(1)); assertEquals(1500L, c.getLong(2))
            c.moveToNext(); assertEquals(2L, c.getLong(0)); assertEquals("SYNCED", c.getString(1)); assertEquals(2000L, c.getLong(2))
        }
        db.query("SELECT id, target_uid, sync_state, updated_at FROM medication_entries").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals(4L, c.getLong(0)); assertEquals("child-a", c.getString(1)); assertEquals("PENDING", c.getString(2)); assertEquals(4500L, c.getLong(3))
        }
        db.execSQL("INSERT INTO quick_marks (date, time_slot, hour, icon, created_at, target_uid, station_id) VALUES ('2026-05-03', 'FULL_DAY', NULL, '🌈', 5000, 'child-a', 23)")
    }

    @Test
    fun schema17File_opensThroughTheProductionRoom3BuilderUnchanged() {
        helper.createDatabase(TEST_DB, 17).apply {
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
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = DiaryDatabase.buildDatabase(context, TEST_DB)
        try {
            runBlocking {
                val dao = db.diaryDao()
                assertEquals(
                    DiaryEntry(id = 1, date = "2026-05-01", overallSeverity = 4, notes = "kevad", createdAt = 1000, stationId = 6, syncState = SyncState.PENDING, updatedAt = 1500),
                    dao.getEntryById(1)
                )
                assertEquals(listOf(DiarySymptom(1, 1, null)), dao.getDiarySymptomsForEntry(1))
                assertEquals(listOf("2026-05-02"), dao.getQuickMarksForDate("2026-05-02", "child-uid").map { it.date })
                assertEquals("the outbox still sees the pending entry", 1, dao.observePendingOutboxCount().first())
            }
            val sqlite = db.getSupportWrapper()
            assertEquals(17, sqlite.version)
            assertEquals(
                listOf(IDENTITY_17),
                sqlite.query("SELECT identity_hash FROM room_master_table").use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
            )
            try {
                sqlite.execSQL(
                    "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id) " +
                        "VALUES (2, '2026-05-01', 'FULL_DAY', NULL, 3, 'second', 3000, NULL, 23)"
                )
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
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(TEST_DB)
        val file = context.getDatabasePath(TEST_DB)
        file.parentFile?.mkdirs()
        InstrumentationRegistry.getInstrumentation().context.assets.open("pollen_diary.db").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        val db = DiaryDatabase.buildDatabase(context, TEST_DB)
        try {
            runBlocking {
                val dao = db.diaryDao()
                assertEquals("kevad '26", dao.getEntryById(1)?.notes)
                assertEquals(listOf(DiarySymptom(2, 2, 5)), dao.getDiarySymptomsForEntry(2))
                assertEquals(4, dao.observePendingOutboxCount().first())
                assertEquals(16, dao.getAllSymptomsOnce().size)
            }
            val sqlite = db.getSupportWrapper()
            assertEquals(17, sqlite.version)
            assertEquals(4, sqlite.query("SELECT name FROM sqlite_master WHERE type = 'trigger'").use { it.count })
            assertEquals("ok", sqlite.query("PRAGMA integrity_check").use { it.moveToFirst(); it.getString(0) })
        } finally {
            db.close()
            context.deleteDatabase(TEST_DB)
        }
    }

    @Test
    fun droppedTablesCheck_failsOnATableTheSchemaDoesNotKnow() {
        helper.createDatabase(TEST_DB, 17).apply {
            execSQL("CREATE TABLE leftover (id INTEGER PRIMARY KEY)")
            close()
        }
        try {
            helper.runMigrationsAndValidate(TEST_DB, 17, true)
        } catch (expected: AssertionError) {
            assertTrue(expected.message.orEmpty(), expected.message.orEmpty().contains("leftover"))
            return
        }
        fail("a table the schema does not know must fail the check")
    }

    private fun entry(id: Long, targetUid: String?, notes: String, severity: Int, createdAt: Long) =
        "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id) " +
            "VALUES ($id, '2026-05-03', 'FULL_DAY', NULL, $severity, '$notes', $createdAt, ${targetUid?.let { "'$it'" } ?: "NULL"}, 23)"

    private fun SupportSQLiteDatabase.recreateSymptomMarksIndexUnderLegacyName() {
        execSQL("DROP INDEX IF EXISTS index_symptom_marks_date_target_uid")
        execSQL("CREATE UNIQUE INDEX index_symptom_marks_date_uid ON symptom_marks (date, target_uid)")
    }

    private fun selfMark(id: Long, date: String, notes: String, createdAt: Long) =
        "INSERT INTO symptom_marks (id, date, notes, created_at, target_uid, station_id) " +
            "VALUES ($id, '$date', '$notes', $createdAt, NULL, 23)"

    private fun indexNames(db: SupportSQLiteDatabase, table: String): Set<String> =
        db.query("PRAGMA index_list('$table')").use { c ->
            generateSequence { if (c.moveToNext()) c else null }
                .map { it.getString(it.getColumnIndexOrThrow("name")) }
                .toSet()
        }

    private fun indexColumns(db: SupportSQLiteDatabase, index: String): List<String> =
        db.query("PRAGMA index_info('$index')").use { c ->
            generateSequence { if (c.moveToNext()) c else null }
                .map { it.getInt(it.getColumnIndexOrThrow("seqno")) to it.getString(it.getColumnIndexOrThrow("name")) }
                .sortedBy { it.first }.map { it.second }.toList()
        }

    private fun indexIsUnique(db: SupportSQLiteDatabase, table: String, index: String): Int =
        db.query("PRAGMA index_list('$table')").use { c ->
            generateSequence { if (c.moveToNext()) c else null }
                .first { it.getString(it.getColumnIndexOrThrow("name")) == index }
                .let { it.getInt(it.getColumnIndexOrThrow("unique")) }
        }

    private companion object {
        const val TEST_DB = "migration-test-pollen_diary.db"
        const val IDENTITY_17 = "dfad2d6c481885a37620962afd7acfc1"
        const val TALLINN = 23
    }
}
