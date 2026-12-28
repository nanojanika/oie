package ee.nano.data.local

import ee.nano.domain.model.DayRecordConstraints
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteException
import androidx.sqlite.execSQL
import ee.nano.testsupport.PlatformDatabaseTest
import ee.nano.testsupport.RoomSql
import ee.nano.testsupport.allRows
import ee.nano.testsupport.testDatabaseBuilder
import ee.nano.testsupport.testDriver
import ee.nano.testsupport.testDatabasePath
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

class DiaryDatabaseLegacyMigrationTest : PlatformDatabaseTest() {

    private lateinit var path: String
    private var opened: DiaryDatabase? = null

    @BeforeTest
    fun setUp() {
        path = testDatabasePath(DB_NAME)
    }

    @AfterTest
    fun tearDown() {
        opened?.close()
        opened = null
        testDatabasePath(DB_NAME)
    }

    @Test
    fun `the migration list here is the contiguous production chain from 1 to 21`() = runTest {
        assertEquals((1..20).toList(), CHAIN.map { it.startVersion })
        assertEquals((2..21).toList(), CHAIN.map { it.endVersion })
        assertEquals(CHAIN.last().endVersion, RoomSql(openProductionDatabase()).version())
    }

    @Test
    fun `a version 1 diary opens at 21 through the production builder with every row intact`() = runTest {
        legacyDatabase(version = 1) { v -> if (v == 1) seedVersion1() }

        val db = openProduction()

        assertEquals(21, db.version())

        assertEquals(
            listOf(
                listOf(1L, "2026-05-01", "FULL_DAY", null, 7L, "kevad", 1_000L, null, 23L),
                listOf(2L, "2026-05-02", "HOURLY", 14L, 3L, "", 2_000L, null, 23L)
            ),
            db.rows(
                "SELECT id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id " +
                    "FROM diary_entries ORDER BY id"
            )
        )
        assertEquals(
            listOf(listOf(1L, 1L, 4L), listOf(1L, 13L, 2L), listOf(2L, 2L, 5L)),
            db.rows("SELECT diary_entry_id, symptom_id, severity FROM diary_symptoms ORDER BY diary_entry_id, symptom_id")
        )
        assertEquals(
            listOf(listOf(1L, 1L, "Kass", "ANIMAL", 3L)),
            db.rows("SELECT id, diary_entry_id, name, category, severity FROM allergen_entries")
        )
        assertEquals(
            listOf(listOf(13L, "Kõhuvalu", "🤢", 1L)),
            db.rows("SELECT id, name_et, icon, is_custom FROM symptom_records WHERE is_custom = 1")
        )
        assertTrue(db.rows("PRAGMA foreign_key_check").isEmpty())
    }

    @Test
    fun `a full-chain upgrade ends with the same predefined symptoms and medications as a fresh install`() = runTest {
        legacyDatabase(version = 1) { v ->
            if (v == 1) seedVersion1()
            if (v == 4) misspellPredefinedMedications()
        }

        val db = openProduction()

        assertEquals(
            FRESH_SYMPTOM_ICONS.map { (name, icon) -> listOf(name, icon) },
            db.rows("SELECT name_et, icon FROM symptom_records WHERE is_custom = 0 ORDER BY id")
        )
        assertEquals(
            FRESH_MEDICATIONS.map { it + listOf<Any?>(null) },
            db.rows("SELECT name, category, icon, is_custom, dosage, target_uid FROM medication_records ORDER BY id")
        )
        assertEquals(1, db.rows("SELECT id FROM symptom_records WHERE id = 13 AND is_custom = 1").size)
    }

    @Test
    fun `a course recorded at version 4 gets disabled reminder defaults and keeps its fields`() = runTest {
        legacyDatabase(version = 4) { v ->
            if (v == 1) seedVersion1()
            if (v == 4) {
                execSQL(
                    "INSERT INTO medication_entries (id, medication_id, start_date, end_date, status, notes, created_at) " +
                        "VALUES (1, 2, '2026-05-01', '2026-05-10', 'COMPLETED', 'hommikul', 5000)"
                )
            }
        }

        val db = openProduction()

        assertEquals(
            listOf(listOf(2L, "2026-05-01", "2026-05-10", "COMPLETED", "hommikul", 5_000L, 0L, 1L, "08:00", null, "DAYS", "", null)),
            db.rows(
                "SELECT medication_id, start_date, end_date, status, notes, created_at, reminder_enabled, " +
                    "reminder_interval_days, reminder_time, target_uid, reminder_type, reminder_weekdays, remote_id " +
                    "FROM medication_entries"
            )
        )
    }

    @Test
    fun `a taken log recorded at version 5 survives and stays one per course and day`() = runTest {
        legacyDatabase(version = 5) { v ->
            if (v == 1) seedVersion1()
            if (v == 5) {
                execSQL(
                    "INSERT INTO medication_entries (id, medication_id, start_date, created_at, reminder_enabled) " +
                        "VALUES (1, 1, '2026-05-01', 5000, 1)"
                )
                execSQL(
                    "INSERT INTO medication_taken_log (medication_entry_id, date, taken_at, taken_by_uid) " +
                        "VALUES (1, '2026-05-02', 6000, 'uid-1')"
                )
            }
        }

        val db = openProduction()

        assertEquals(
            listOf(listOf(1L, "2026-05-02", 6_000L, "uid-1")),
            db.rows("SELECT medication_entry_id, date, taken_at, taken_by_uid FROM medication_taken_log")
        )
        assertConstraintFails(
            db,
            "INSERT INTO medication_taken_log (medication_entry_id, date, taken_at, taken_by_uid) VALUES (1, '2026-05-02', 7000, 'uid-2')",
            "UNIQUE constraint failed: medication_taken_log"
        )
    }

    @Test
    fun `the 6 to 7 icon swap changes predefined symptoms only and adds the three new ones once`() = runTest {
        legacyDatabase(version = 6) { v ->
            if (v == 1) seedVersion1()
            if (v == 6) execSQL("INSERT INTO symptom_records (name_et, icon, is_custom) VALUES ('Köha', '🐸', 1)")
        }

        val db = openProduction()

        assertEquals(
            listOf(listOf("🗣", 0L), listOf("🐸", 1L)),
            db.rows("SELECT icon, is_custom FROM symptom_records WHERE name_et = 'Köha' ORDER BY is_custom")
        )
        assertEquals("😮", db.rows("SELECT icon FROM symptom_records WHERE name_et = 'Kurgu sügelus'").single()[0])
        listOf("Põletikuline nohu", "Ninaverejooks", "Palavik").forEach { name ->
            assertEquals(1, db.rows("SELECT id FROM symptom_records WHERE name_et = ?", name).size, name)
        }
    }

    @Test
    fun `6 to 7 adds no predefined twin of a custom symptom that already has the name`() = runTest {
        legacyDatabase(version = 6) { v ->
            if (v == 1) seedVersion1()
            if (v == 6) execSQL("INSERT INTO symptom_records (name_et, icon, is_custom) VALUES ('Palavik ', '🥵', 1)")
        }

        val db = openProduction()

        assertEquals(
            listOf(listOf("🥵", 1L)),
            db.rows("SELECT icon, is_custom FROM symptom_records WHERE TRIM(name_et) = 'Palavik'")
        )
        listOf("Põletikuline nohu", "Ninaverejooks").forEach { name ->
            assertEquals(listOf(listOf(0L)), db.rows("SELECT is_custom FROM symptom_records WHERE name_et = ?", name), name)
        }
    }

    @Test
    fun `the 7 to 8 rename corrects predefined medication names and leaves custom ones`() = runTest {
        legacyDatabase(version = 7) { v ->
            if (v == 1) seedVersion1()
            if (v == 7) {
                misspellPredefinedMedications()
                execSQL(
                    "INSERT INTO medication_records (name, dosage, category, icon, is_custom, created_at) " +
                        "VALUES ('Feksofenadiiin', '120 mg', 'ANTIHISTAMINE', '💊', 1, 9000)"
                )
            }
        }

        val db = openProduction()

        assertEquals(
            FRESH_MEDICATIONS,
            db.rows(
                "SELECT name, category, icon, is_custom, dosage FROM medication_records WHERE is_custom = 0 ORDER BY id"
            )
        )
        assertEquals(
            listOf(listOf("Feksofenadiiin", "120 mg")),
            db.rows("SELECT name, dosage FROM medication_records WHERE is_custom = 1")
        )
    }

    @Test
    fun `marks from version 8 become self records at Tallinn - one self mark per date`() = runTest {
        legacyDatabase(version = 12) { v ->
            if (v == 1) seedVersion1()
            if (v == 8) {
                execSQL("INSERT INTO symptom_marks (date, notes, created_at) VALUES ('2026-05-03', 'halb päev', 8000)")
                execSQL("INSERT INTO quick_marks (date, time_slot, hour, icon, created_at) VALUES ('2026-05-03', 'HOURLY', 9, '🤧', 8100)")
                execSQL("INSERT INTO custom_icons (icon) VALUES ('🌼')")
            }
            if (v == 12) {
                assertEquals(
                    listOf(listOf("2026-05-03", "HOURLY", 9L, "🤧", 8_100L, null, 23L)),
                    rows("SELECT date, time_slot, hour, icon, created_at, target_uid, station_id FROM quick_marks")
                )
                assertEquals(listOf(listOf("🌼")), rows("SELECT icon FROM custom_icons"))
            }
        }

        val db = openProduction()

        assertEquals(
            listOf(listOf("2026-05-03", "halb päev", 8_000L, null, 23L)),
            db.rows("SELECT date, notes, created_at, target_uid, station_id FROM symptom_marks")
        )
        assertConstraintFails(
            db,
            "INSERT INTO symptom_marks (date, notes, created_at, target_uid, station_id) VALUES ('2026-05-03', '', 8200, NULL, 23)",
            DayRecordConstraints.ONE_SELF_MARK_PER_DATE
        )
        db.execSQL("INSERT INTO symptom_marks (date, notes, created_at, target_uid, station_id) VALUES ('2026-05-03', '', 8300, 'u1', 23)")
        db.execSQL("INSERT INTO symptom_marks (date, notes, created_at, target_uid, station_id) VALUES ('2026-05-03', '', 8400, 'u2', 23)")
        assertConstraintFails(
            db,
            "INSERT INTO symptom_marks (date, notes, created_at, target_uid, station_id) VALUES ('2026-05-03', '', 8500, 'u1', 23)",
            "UNIQUE constraint failed: symptom_marks"
        )
    }

    @Test
    fun `13 to 14 turns the one-tap sentinel and every off-scale feeling into not rated and keeps 1 to 5`() = runTest {
        legacyDatabase(version = 13) { v ->
            if (v == 1) seedVersion1()
            if (v == 13) {
                execSQL(
                    "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id) " +
                        "VALUES (3, '2026-05-03', 'FULL_DAY', NULL, 7, '', 3000, NULL, 23)"
                )
                execSQL("INSERT INTO diary_symptoms (diary_entry_id, symptom_id, severity) VALUES (3, 1, 7), (3, 2, 0), (3, 3, 1)")
            }
        }

        val db = openProduction()

        assertEquals(
            listOf(
                listOf(1L, 1L, 4L), listOf(1L, 13L, 2L), listOf(2L, 2L, 5L),
                listOf(3L, 1L, null), listOf(3L, 2L, null), listOf(3L, 3L, 1L)
            ),
            db.rows("SELECT diary_entry_id, symptom_id, severity FROM diary_symptoms ORDER BY diary_entry_id, symptom_id")
        )
        db.execSQL("INSERT INTO diary_symptoms (diary_entry_id, symptom_id, severity) VALUES (2, 1, NULL)")
        db.execSQL("PRAGMA foreign_keys = ON")
        db.execSQL("DELETE FROM diary_entries WHERE id = 3")
        assertEquals(listOf(listOf(0L)), db.rows("SELECT COUNT(*) FROM diary_symptoms WHERE diary_entry_id = 3"))
        assertEquals(
            listOf(listOf("index_diary_symptoms_diary_entry_id"), listOf("index_diary_symptoms_symptom_id")),
            db.rows("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'diary_symptoms' AND name LIKE 'index_%' ORDER BY name")
        )
    }

    @Test
    fun `14 to 15 collapses a person's entries of one date onto the earliest and folds their records`() = runTest {
        legacyDatabase(version = 14) { v ->
            if (v == 1) seedVersion1()
            if (v == 14) {
                execSQL(entrySql(id = 10, date = "2026-05-01", notes = "  kevad ", severity = 9, createdAt = 5000, targetUid = null))
                execSQL(entrySql(id = 11, date = "2026-05-01", notes = "õhtu", severity = 2, createdAt = 4000, targetUid = null))
                execSQL("INSERT INTO diary_symptoms (diary_entry_id, symptom_id, severity) VALUES (10, 1, 5), (10, 2, NULL), (11, 13, NULL), (11, 3, 1)")
                execSQL(
                    "INSERT INTO allergen_entries (id, diary_entry_id, name, category, severity) VALUES (5, 10, 'Kass', 'ANIMAL', 4), (6, 11, 'Kask', 'FOOD', 2), (7, 11, 'Kass', 'ANIMAL', 1)"
                )
                execSQL(entrySql(id = 21, date = "2026-05-01", notes = "b", severity = 3, createdAt = 700, targetUid = "child-a"))
                execSQL(entrySql(id = 20, date = "2026-05-01", notes = "a", severity = 1, createdAt = 700, targetUid = "child-a"))
                execSQL(entrySql(id = 30, date = "2026-05-01", notes = "", severity = 5, createdAt = 100, targetUid = "child-b"))
            }
        }

        val db = openProduction()

        assertEquals(
            listOf(
                listOf(1L, "2026-05-01", null, "kevad\nõhtu", 9L, 1_000L),
                listOf(2L, "2026-05-02", null, "", 3L, 2_000L),
                listOf(20L, "2026-05-01", "child-a", "a\nb", 3L, 700L),
                listOf(30L, "2026-05-01", "child-b", "", 5L, 100L)
            ),
            db.rows("SELECT id, date, target_uid, notes, overall_severity, created_at FROM diary_entries ORDER BY id")
        )
        assertEquals(
            listOf(listOf(1L, 1L, 5L), listOf(1L, 2L, null), listOf(1L, 3L, 1L), listOf(1L, 13L, 2L), listOf(2L, 2L, 5L)),
            db.rows("SELECT diary_entry_id, symptom_id, severity FROM diary_symptoms ORDER BY diary_entry_id, symptom_id")
        )
        assertEquals(
            listOf(listOf(1L, "Kask", "FOOD", 2L), listOf(1L, "Kass", "ANIMAL", 4L)),
            db.rows("SELECT diary_entry_id, name, category, severity FROM allergen_entries ORDER BY name")
        )
        assertEquals(
            listOf(
                listOf("DIARY_ENTRY", 11L, 1L, null),
                listOf("DIARY_ENTRY", 10L, 1L, null),
                listOf("DIARY_ENTRY", 21L, 20L, "child-a"),
                listOf("RECONCILE_SELF_MARKS", 0L, 0L, null)
            ),
            db.rows("SELECT kind, loser_id, survivor_id, target_uid FROM pending_remote_cleanups ORDER BY id")
        )
        assertConstraintFails(
            db,
            entrySql(id = 40, date = "2026-05-01", notes = "", severity = 5, createdAt = 9000, targetUid = null),
            DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE
        )
        assertConstraintFails(db, "UPDATE diary_entries SET date = '2026-05-01' WHERE id = 2", DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE)
        assertConstraintFails(
            db,
            entrySql(id = 41, date = "2026-05-01", notes = "", severity = 5, createdAt = 9000, targetUid = "child-a"),
            "UNIQUE constraint failed: diary_entries"
        )
        assertConstraintFails(
            db,
            "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id) " +
                "VALUES (NULL, '2026-05-01', 'FULL_DAY', NULL, 5, '', 9000, NULL, 23)",
            DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE
        )
        assertConstraintFails(
            db,
            "INSERT INTO symptom_marks (id, date, notes, created_at, target_uid, station_id) VALUES (NULL, '2026-05-01', '', 1, NULL, 23), (NULL, '2026-05-01', '', 2, NULL, 23)",
            DayRecordConstraints.ONE_SELF_MARK_PER_DATE
        )
        db.execSQL(entrySql(id = 42, date = "2026-05-03", notes = "", severity = 5, createdAt = 9000, targetUid = null))
        db.execSQL(entrySql(id = 43, date = "2026-05-01", notes = "", severity = 5, createdAt = 9000, targetUid = "child-c"))
    }

    @Test
    fun `15 to 16 keeps every uploaded row as synced - stamped with its own recording time`() = runTest {
        legacyDatabase(version = 16) { v ->
            if (v == 1) seedVersion1()
            if (v == 15) {
                execSQL(
                    "INSERT INTO quick_marks (id, date, time_slot, hour, icon, created_at, target_uid, station_id) VALUES (3, '2026-05-03', 'FULL_DAY', NULL, '💧', 3000, NULL, 23)"
                )
                execSQL("INSERT INTO symptom_marks (id, date, notes, created_at, target_uid, station_id) VALUES (4, '2026-05-04', '', 4000, 'child-a', 23)")
                execSQL(
                    "INSERT INTO medication_records (id, name, dosage, category, icon, is_custom, target_uid, created_at) VALUES (50, 'Oma', '', 'OTHER', '', 1, NULL, 5000)"
                )
                execSQL(
                    "INSERT INTO medication_entries (id, medication_id, start_date, status, notes, created_at, reminder_enabled, " +
                        "reminder_interval_days, reminder_time, reminder_type, reminder_weekdays) VALUES (6, 50, '2026-05-01', 'ACTIVE', '', 6000, 0, 1, '08:00', 'DAYS', '')"
                )
                execSQL("INSERT INTO medication_taken_log (id, medication_entry_id, date, taken_at, taken_by_uid) VALUES (7, 6, '2026-05-02', 7000, NULL)")
            }
            if (v == 16) {
                assertEquals(listOf(listOf(3L, "SYNCED", 3_000L)), rows("SELECT id, sync_state, updated_at FROM quick_marks"))
            }
        }

        val db = openProduction()

        assertEquals(
            listOf(listOf(1L, "SYNCED", 1_000L), listOf(2L, "SYNCED", 2_000L)),
            db.rows("SELECT id, sync_state, updated_at FROM diary_entries ORDER BY id")
        )
        assertEquals(listOf(listOf(4L, "SYNCED", 4_000L)), db.rows("SELECT id, sync_state, updated_at FROM symptom_marks"))
        assertEquals(listOf(listOf(50L, "SYNCED", 5_000L)), db.rows("SELECT id, sync_state, updated_at FROM medication_records WHERE is_custom = 1"))
        assertEquals(listOf(listOf(6L, "SYNCED", 6_000L)), db.rows("SELECT id, sync_state, updated_at FROM medication_entries"))
        assertEquals(listOf(listOf(7L, "SYNCED", 7_000L)), db.rows("SELECT id, sync_state, updated_at FROM medication_taken_log"))
        assertEquals(emptyList<List<Any?>>(), db.rows("SELECT id FROM medication_records WHERE sync_state != 'SYNCED'"))
    }

    @Test
    fun `16 to 17 indexes quick marks by date and person and courses by person and changes no row`() = runTest {
        legacyDatabase(version = 17) { v ->
            if (v == 1) seedVersion1()
            if (v == 16) {
                execSQL(
                    "INSERT INTO quick_marks (id, date, time_slot, hour, icon, created_at, target_uid, station_id, sync_state, updated_at) VALUES (3, '2026-05-03', 'FULL_DAY', NULL, '💧', 3000, NULL, 23, 'PENDING', 3500)"
                )
                execSQL(
                    "INSERT INTO quick_marks (id, date, time_slot, hour, icon, created_at, target_uid, station_id, sync_state, updated_at) VALUES (4, '2026-05-03', 'HOURLY', 14, '💧', 4000, 'child-a', 23, 'SYNCED', 4000)"
                )
                execSQL(
                    "INSERT INTO medication_records (id, name, dosage, category, icon, is_custom, target_uid, created_at) VALUES (50, 'Oma', '', 'OTHER', '', 1, 'child-a', 5000)"
                )
                execSQL(
                    "INSERT INTO medication_entries (id, medication_id, start_date, status, notes, created_at, reminder_enabled, " +
                        "reminder_interval_days, reminder_time, reminder_type, reminder_weekdays, target_uid) VALUES (6, 50, '2026-05-01', 'ACTIVE', '', 6000, 0, 1, '08:00', 'DAYS', '', 'child-a')"
                )
            }
            if (v == 17) {
                assertEquals(
                    listOf(listOf(3L, "2026-05-03", null, "PENDING", 3_500L), listOf(4L, "2026-05-03", "child-a", "SYNCED", 4_000L)),
                    rows("SELECT id, date, target_uid, sync_state, updated_at FROM quick_marks ORDER BY id")
                )
                assertEquals(
                    listOf(listOf(0L, "date"), listOf(1L, "target_uid")),
                    rows("SELECT seqno, name FROM pragma_index_info('index_quick_marks_date_target_uid') ORDER BY seqno")
                )
                assertEquals(
                    listOf(listOf(0L)),
                    rows("SELECT \"unique\" FROM pragma_index_list('quick_marks') WHERE name = 'index_quick_marks_date_target_uid'")
                )
                execSQL(
                    "INSERT INTO quick_marks (date, time_slot, hour, icon, created_at, target_uid, station_id) VALUES ('2026-05-03', 'FULL_DAY', NULL, '🌈', 5000, 'child-a', 23)"
                )
            }
        }

        val db = openProduction()

        assertEquals(listOf(listOf(6L, "child-a", "SYNCED")), db.rows("SELECT id, target_uid, sync_state FROM medication_entries"))
        assertEquals(
            listOf(listOf("target_uid")),
            db.rows("SELECT name FROM pragma_index_info('index_medication_entries_target_uid')")
        )
    }

    @Test
    fun `17 to 18 adds an empty author to marks - entries and courses and keeps every row`() = runTest {
        legacyDatabase(version = 17) { v ->
            if (v == 1) seedVersion1()
            if (v == 17) {
                execSQL(
                    "INSERT INTO symptom_marks (id, date, notes, created_at, target_uid, station_id, sync_state, updated_at) VALUES (7, '2026-05-03', 'halb', 3000, NULL, 23, 'PENDING', 3500)"
                )
                execSQL(
                    "INSERT INTO symptom_marks (id, date, notes, created_at, target_uid, station_id, sync_state, updated_at) VALUES (8, '2026-05-03', '', 4000, 'child-a', 6, 'SYNCED', 4000)"
                )
                execSQL(
                    "INSERT INTO medication_records (id, name, dosage, category, icon, is_custom, target_uid, created_at) VALUES (50, 'Oma', '', 'OTHER', '', 1, 'child-a', 5000)"
                )
                execSQL(
                    "INSERT INTO medication_entries (id, medication_id, start_date, status, notes, created_at, reminder_enabled, " +
                        "reminder_interval_days, reminder_time, reminder_type, reminder_weekdays, target_uid) VALUES (6, 50, '2026-05-01', 'ACTIVE', 'hommikul', 6000, 0, 1, '08:00', 'DAYS', '', 'child-a')"
                )
                execSQL(
                    "INSERT INTO medication_taken_log (id, medication_entry_id, date, taken_at, taken_by_uid) VALUES (9, 6, '2026-05-02', 7000, 'parent-uid')"
                )
            }
        }

        val db = openProduction()

        assertEquals(21, db.version())
        assertEquals(
            listOf(
                listOf(7L, "2026-05-03", "halb", 3_000L, null, 23L, "PENDING", 3_500L, null),
                listOf(8L, "2026-05-03", "", 4_000L, "child-a", 6L, "SYNCED", 4_000L, null)
            ),
            db.rows("SELECT id, date, notes, created_at, target_uid, station_id, sync_state, updated_at, author_uid FROM symptom_marks ORDER BY id")
        )
        assertEquals(
            listOf(listOf(1L, "2026-05-01", "kevad", null), listOf(2L, "2026-05-02", "", null)),
            db.rows("SELECT id, date, notes, author_uid FROM diary_entries ORDER BY id")
        )
        assertEquals(
            listOf(listOf(6L, 50L, "2026-05-01", "hommikul", "child-a", null)),
            db.rows("SELECT id, medication_id, start_date, notes, target_uid, author_uid FROM medication_entries")
        )
        assertEquals(listOf(listOf(9L, "parent-uid")), db.rows("SELECT id, taken_by_uid FROM medication_taken_log"))
        listOf("symptom_marks", "diary_entries", "medication_entries").forEach { table ->
            assertEquals(
                listOf(listOf("TEXT", 0L, null)),
                db.rows("SELECT type, \"notnull\", dflt_value FROM pragma_table_info('$table') WHERE name = 'author_uid'"),
                table
            )
        }
        listOf("medication_records", "medication_taken_log").forEach { table ->
            assertEquals(emptyList(), db.rows("SELECT name FROM pragma_table_info('$table') WHERE name = 'author_uid'"), table)
        }
        db.execSQL("UPDATE symptom_marks SET author_uid = 'parent-uid' WHERE id = 8")
        assertEquals(listOf(listOf("parent-uid")), db.rows("SELECT author_uid FROM symptom_marks WHERE id = 8"))
    }

    @Test
    fun `18 to 19 adds an empty measured pollen table keyed by station - indicator and date and keeps every diary row`() = runTest {
        legacyDatabase(version = 18) { v -> if (v == 1) seedVersion1() }

        val db = openProduction()

        assertEquals(21, db.version())
        assertEquals(emptyList(), db.rows("SELECT * FROM measured_pollen"))
        assertEquals(
            listOf(
                listOf("station", "INTEGER", 1L, 1L), listOf("indicator", "INTEGER", 1L, 2L), listOf("date", "TEXT", 1L, 3L),
                listOf("measured", "TEXT", 1L, 0L), listOf("value", "TEXT", 1L, 0L), listOf("remote_id", "INTEGER", 0L, 0L),
                listOf("saved_at", "INTEGER", 1L, 0L)
            ),
            db.rows("SELECT name, type, \"notnull\", pk FROM pragma_table_info('measured_pollen') ORDER BY cid")
        )
        assertEquals(
            listOf(listOf(1L, "2026-05-01", "kevad"), listOf(2L, "2026-05-02", "")),
            db.rows("SELECT id, date, notes FROM diary_entries ORDER BY id")
        )

        db.execSQL("INSERT INTO measured_pollen VALUES (23, 44, '2026-05-01', '2026-05-01 01:00:00', '3', NULL, 1000)")
        db.execSQL("INSERT OR REPLACE INTO measured_pollen VALUES (23, 44, '2026-05-01', '2026-05-01 01:00:00', '7', 12, 2000)")
        assertEquals(listOf(listOf("7", 12L, 2000L)), db.rows("SELECT value, remote_id, saved_at FROM measured_pollen"))
    }

    @Test
    fun `19 to 20 keeps every day mark as marked and lets a mark keep only its note`() = runTest {
        legacyDatabase(version = 19) { v ->
            if (v == 1) seedVersion1()
            if (v == 19) {
                execSQL(
                    "INSERT INTO symptom_marks (id, date, notes, created_at, target_uid, station_id, sync_state, updated_at) VALUES (7, '2026-05-03', 'halb', 3000, NULL, 23, 'SYNCED', 3500)"
                )
            }
        }

        val db = openProduction()

        assertEquals(21, db.version())
        assertEquals(listOf(listOf(7L, "halb", 1L)), db.rows("SELECT id, notes, marked FROM symptom_marks"))
        assertEquals(
            listOf(listOf("INTEGER", 1L, "1")),
            db.rows("SELECT type, \"notnull\", dflt_value FROM pragma_table_info('symptom_marks') WHERE name = 'marked'")
        )
        db.execSQL("UPDATE symptom_marks SET marked = 0 WHERE id = 7")
        assertEquals(listOf(listOf("halb", 0L)), db.rows("SELECT notes, marked FROM symptom_marks"))
    }

    @Test
    fun `20 to 21 drops two retired tables and their unsent deletions and keeps every other table's rows`() = runTest {
        var before = emptyMap<String, List<List<Any?>>>()
        legacyDatabase(version = 20) { v ->
            if (v == 1) seedVersion1()
            if (v == 20) {
                seedVersion20()
                before = KEPT_TABLES.associateWith { rows("SELECT * FROM $it ORDER BY 1, 2, 3") }
                assertTrue(before.values.none { it.isEmpty() }, before.filterValues { it.isEmpty() }.keys.toString())
                assertEquals(setOf("quick_marks", "custom_icons"), tableNames(rows(TABLES)) - KEPT_TABLES)
            }
        }

        val db = openProduction()

        assertEquals(21, db.version())
        assertEquals(KEPT_TABLES, tableNames(db.rows(TABLES)))
        (KEPT_TABLES - "pending_remote_cleanups").forEach { table ->
            assertEquals(before.getValue(table), db.rows("SELECT * FROM $table ORDER BY 1, 2, 3"), table)
        }
        assertEquals(
            before.getValue("pending_remote_cleanups").filter { it[1] != "DELETE_QUICK_MARK" },
            db.rows("SELECT * FROM pending_remote_cleanups ORDER BY id")
        )
        assertEquals(
            listOf(listOf("DELETE_SYMPTOM_MARK", 91L, null), listOf("DELETE_DIARY_ENTRY", 93L, "child-a")),
            db.rows("SELECT kind, loser_id, target_uid FROM pending_remote_cleanups WHERE loser_id > 90 ORDER BY id")
        )
        assertEquals(emptyList(), db.rows("SELECT name FROM sqlite_master WHERE name LIKE '%quick%' OR name LIKE '%custom_icon%'"))
    }

    @Test
    fun `the whole chain from version 1 drops the retired tables with their rows and keeps the diary`() = runTest {
        legacyDatabase(version = 1) { v -> if (v == 1) seedVersion1() }

        val db = openProduction()

        assertEquals(21, db.version())
        assertEquals(KEPT_TABLES, tableNames(db.rows(TABLES)))
        assertEquals(listOf(listOf(2L)), db.rows("SELECT COUNT(*) FROM diary_entries"))
        assertEquals(listOf(listOf(3L)), db.rows("SELECT COUNT(*) FROM diary_symptoms"))
        assertEquals(listOf(listOf(1L)), db.rows("SELECT COUNT(*) FROM allergen_entries"))
    }

    @Test
    fun `7 to 8 merges a misspelled predefined medication into the user's correctly spelled one`() = runTest {
        legacyDatabase(version = 7) { v ->
            if (v == 1) seedVersion1()
            if (v == 7) {
                misspellPredefinedMedications()
                execSQL(
                    "INSERT INTO medication_records (id, name, dosage, category, icon, is_custom, created_at) " +
                        "VALUES (500, 'Feksofenadiin', '180 mg', 'ANTIHISTAMINE', '💊', 1, 9000)"
                )
                execSQL(
                    "INSERT INTO medication_entries (id, medication_id, start_date, end_date, status, notes, created_at) " +
                        "SELECT 70, id, '2026-05-01', NULL, 'ACTIVE', 'kevadkuur', 9100 " +
                        "FROM medication_records WHERE name = 'Feksofenadiiin'"
                )
                execSQL(
                    "INSERT INTO medication_taken_log (medication_entry_id, date, taken_at) VALUES (70, '2026-05-02', 9200)"
                )
            }
        }

        val db = openProduction()

        assertEquals(
            listOf(listOf(500L, 1L, "180 mg")),
            db.rows("SELECT id, is_custom, dosage FROM medication_records WHERE name IN ('Feksofenadiin', 'Feksofenadiiin')")
        )
        assertEquals(
            listOf(listOf(500L, "2026-05-01", "kevadkuur")),
            db.rows("SELECT medication_id, start_date, notes FROM medication_entries WHERE id = 70")
        )
        assertEquals(1, db.rows("SELECT id FROM medication_taken_log WHERE medication_entry_id = 70").size)
        assertEquals(
            listOf(listOf("Loratadiin (Claritin)"), listOf("Flutikasoon (Flixonase)")),
            db.rows(
                "SELECT name FROM medication_records WHERE name IN ('Loratadiin (Claritin)', 'Flutikasoon (Flixonase)') " +
                    "AND is_custom = 0 ORDER BY id"
            )
        )
    }

    @Test
    fun `7 to 8 prefers a predefined row with the corrected name as the merge target`() = runTest {
        legacyDatabase(version = 7) { v ->
            if (v == 1) seedVersion1()
            if (v == 7) {
                misspellPredefinedMedications()
                execSQL(
                    "INSERT INTO medication_records (id, name, dosage, category, icon, is_custom, created_at) " +
                        "VALUES (600, 'Feksofenadiin ', '', 'ANTIHISTAMINE', '💊', 1, 9000), " +
                        "(601, 'Feksofenadiin', '', 'ANTIHISTAMINE', '💊', 0, 9000)"
                )
                execSQL(
                    "INSERT INTO medication_entries (id, medication_id, start_date, created_at) " +
                        "SELECT 71, id, '2026-05-01', 9100 FROM medication_records WHERE name = 'Feksofenadiiin'"
                )
            }
        }

        val db = openProduction()

        assertEquals(
            listOf(listOf(600L, 1L), listOf(601L, 0L)),
            db.rows("SELECT id, is_custom FROM medication_records WHERE name LIKE 'Feksofenadi%' ORDER BY id")
        )
        assertEquals(601L, db.rows("SELECT medication_id FROM medication_entries WHERE id = 71").single()[0])
    }

    private fun SQLiteConnection.misspellPredefinedMedications() {
        execSQL("UPDATE medication_records SET name = 'Loratadiiin (Claritin)' WHERE name = 'Loratadiin (Claritin)'")
        execSQL("UPDATE medication_records SET name = 'Feksofenadiiin' WHERE name = 'Feksofenadiin'")
        execSQL("UPDATE medication_records SET name = 'Flutikasooon (Flixonase)' WHERE name = 'Flutikasoon (Flixonase)'")
    }

    private fun tableNames(rows: List<List<Any?>>): Set<String> = rows.map { it.single() as String }.toSet()

    private fun SQLiteConnection.rows(sql: String): List<List<Any?>> = prepare(sql).use { it.allRows() }

    private fun SQLiteConnection.seedVersion20() {
        execSQL(
            "INSERT INTO quick_marks (date, time_slot, hour, icon, created_at, target_uid, station_id, sync_state, updated_at) VALUES ('2026-05-03', 'HOURLY', 9, '🤧', 8100, NULL, 23, 'PENDING', 8100)"
        )
        execSQL("INSERT INTO custom_icons (icon) VALUES ('🌼')")
        execSQL(
            "INSERT INTO symptom_marks (id, date, notes, created_at, target_uid, station_id, sync_state, updated_at, author_uid, marked) VALUES (7, '2026-05-03', 'halb', 3000, NULL, 23, 'PENDING', 3500, 'parent', 0), (8, '2026-05-03', '', 3100, 'child-a', 8, 'SYNCED', 3600, NULL, 1)"
        )
        execSQL(
            "INSERT INTO medication_records (id, name, dosage, category, icon, is_custom, target_uid, created_at, sync_state, updated_at) VALUES (50, 'Oma', '5 mg', 'OTHER', '💊', 1, 'child-a', 5000, 'PENDING', 5100)"
        )
        execSQL(
            "INSERT INTO medication_entries (id, medication_id, start_date, status, notes, created_at, reminder_enabled, reminder_interval_days, reminder_time, " +
                "reminder_type, reminder_weekdays, target_uid, remote_id, sync_state, updated_at) VALUES (6, 50, '2026-05-01', 'ACTIVE', 'hommikul', 6000, 1, 2, '07:30', 'DAYS', '', 'child-a', 60, 'SYNCED', 6100)"
        )
        execSQL(
            "INSERT INTO medication_taken_log (id, medication_entry_id, date, taken_at, taken_by_uid, sync_state, updated_at) VALUES (9, 6, '2026-05-02', 7000, 'parent', 'PENDING', 7100)"
        )
        execSQL("INSERT INTO measured_pollen VALUES (23, 44, '2026-05-01', '2026-05-01 01:00:00', '3', NULL, 1000)")
        execSQL(
            "INSERT INTO pending_remote_cleanups (kind, loser_id, survivor_id, target_uid) VALUES ('DELETE_SYMPTOM_MARK', 91, 0, NULL), ('DELETE_QUICK_MARK', 92, 0, NULL), ('DELETE_DIARY_ENTRY', 93, 0, 'child-a'), ('DELETE_QUICK_MARK', 94, 0, 'child-a')"
        )
    }

    private suspend fun legacyDatabase(version: Int, seed: SQLiteConnection.(atVersion: Int) -> Unit) {
        testDriver().open(path).use { db ->
            V1_SCHEMA.forEach { db.execSQL(it) }
            db.execSQL("PRAGMA user_version = 1")
            db.seed(1)
            CHAIN.take(version - 1).forEach { migration ->
                migration.migrate(db)
                db.seed(migration.endVersion)
            }
            db.execSQL("PRAGMA user_version = $version")
        }
    }

    private suspend fun openProduction(): RoomSql =
        RoomSql(openProductionDatabase()).also { db ->
            assertTrue(db.rows("PRAGMA foreign_key_check").isEmpty(), "dangling foreign keys after the upgrade")
        }

    private fun openProductionDatabase(): DiaryDatabase =
        DiaryDatabase.buildDatabase(testDatabaseBuilder(DB_NAME), testDriver()).also { opened = it }

    private fun SQLiteConnection.seedVersion1() {
        V1_SYMPTOMS.forEach { (name, icon) ->
            execSQL("INSERT INTO symptom_records (name_et, icon, is_custom) VALUES (?, ?, 0)", arrayOf(name, icon))
        }
        execSQL("INSERT INTO symptom_records (id, name_et, icon, is_custom) VALUES (13, 'Kõhuvalu', '🤢', 1)")
        execSQL(
            "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at) " +
                "VALUES (1, '2026-05-01', 'FULL_DAY', NULL, 7, 'kevad', 1000)"
        )
        execSQL(
            "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at) " +
                "VALUES (2, '2026-05-02', 'HOURLY', 14, 3, '', 2000)"
        )
        execSQL("INSERT INTO diary_symptoms (diary_entry_id, symptom_id, severity) VALUES (1, 1, 4), (1, 13, 2), (2, 2, 5)")
        execSQL("INSERT INTO allergen_entries (id, diary_entry_id, name, category, severity) VALUES (1, 1, 'Kass', 'ANIMAL', 3)")
    }

    private fun entrySql(id: Long, date: String, notes: String, severity: Int, createdAt: Long, targetUid: String?) =
        "INSERT INTO diary_entries (id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id) " +
            "VALUES ($id, '$date', 'FULL_DAY', NULL, $severity, '$notes', $createdAt, ${targetUid?.let { "'$it'" } ?: "NULL"}, 23)"

    private suspend fun assertConstraintFails(db: RoomSql, sql: String, reason: String) {
        try {
            db.execSQL(sql)
        } catch (expected: SQLiteException) {
            assertTrue(expected.message.orEmpty().contains(reason), "expected \"$reason\" in: ${expected.message}")
            return
        }
        fail("expected a constraint failure ($reason) for: $sql")
    }

    private companion object {
        const val DB_NAME = "pollen_diary.db"
        const val TABLES = "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('room_master_table', 'android_metadata')"

        val KEPT_TABLES = setOf(
            "diary_entries", "symptom_records", "diary_symptoms", "allergen_entries", "symptom_marks", "medication_records",
            "medication_entries", "medication_taken_log", "pending_remote_cleanups", "measured_pollen",
        )

        val CHAIN: List<Migration> = listOf(
            DiaryDatabase.MIGRATION_1_2, DiaryDatabase.MIGRATION_2_3, DiaryDatabase.MIGRATION_3_4,
            DiaryDatabase.MIGRATION_4_5, DiaryDatabase.MIGRATION_5_6, DiaryDatabase.MIGRATION_6_7,
            DiaryDatabase.MIGRATION_7_8, DiaryDatabase.MIGRATION_8_9, DiaryDatabase.MIGRATION_9_10,
            DiaryDatabase.MIGRATION_10_11, DiaryDatabase.MIGRATION_11_12, DiaryDatabase.MIGRATION_12_13,
            DiaryDatabase.MIGRATION_13_14, DiaryDatabase.MIGRATION_14_15, DiaryDatabase.MIGRATION_15_16,
            DiaryDatabase.MIGRATION_16_17, DiaryDatabase.MIGRATION_17_18,
            DiaryDatabase.MIGRATION_18_19,
            DiaryDatabase.MIGRATION_19_20, DiaryDatabase.MIGRATION_20_21
        )

        val V1_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `diary_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` TEXT NOT NULL, " +
                "`time_slot` TEXT NOT NULL, `hour` INTEGER, `overall_severity` INTEGER NOT NULL, `notes` TEXT NOT NULL, " +
                "`created_at` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `symptom_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name_et` TEXT NOT NULL, `icon` TEXT NOT NULL, `is_custom` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `diary_symptoms` (`diary_entry_id` INTEGER NOT NULL, `symptom_id` INTEGER NOT NULL, " +
                "`severity` INTEGER NOT NULL, PRIMARY KEY(`diary_entry_id`, `symptom_id`), " +
                "FOREIGN KEY(`diary_entry_id`) REFERENCES `diary_entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`symptom_id`) REFERENCES `symptom_records`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_diary_symptoms_diary_entry_id` ON `diary_symptoms` (`diary_entry_id`)",
            "CREATE INDEX IF NOT EXISTS `index_diary_symptoms_symptom_id` ON `diary_symptoms` (`symptom_id`)",
            "CREATE TABLE IF NOT EXISTS `allergen_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`diary_entry_id` INTEGER NOT NULL, `name` TEXT NOT NULL, `category` TEXT NOT NULL, `severity` INTEGER NOT NULL, " +
                "FOREIGN KEY(`diary_entry_id`) REFERENCES `diary_entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_allergen_entries_diary_entry_id` ON `allergen_entries` (`diary_entry_id`)",
            "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
            "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'v1-identity-hash')"
        )

        val V1_SYMPTOMS = listOf(
            "Aevastamine" to "🤧", "Nohu" to "🤒", "Sügelus" to "🫳", "Köha" to "😮",
            "Silmade punetus" to "👁", "Lööve" to "🔴", "Hingamisraskused" to "😤", "Peavalu" to "🤕",
            "Väsimus" to "😴", "Kurgu sügelus" to "🗣", "Nina ummistus" to "👃", "Pisaravool" to "😢"
        )

        val FRESH_SYMPTOM_ICONS = linkedMapOf(
            "Aevastamine" to "🤧", "Nohu" to "🤒", "Sügelus" to "🫳", "Köha" to "🗣",
            "Silmade punetus" to "👁", "Lööve" to "🔴", "Hingamisraskused" to "😤", "Peavalu" to "🤕",
            "Väsimus" to "😴", "Kurgu sügelus" to "😮", "Nina ummistus" to "👃", "Pisaravool" to "😢",
            "Põletikuline nohu" to "🔥", "Ninaverejooks" to "🩸", "Palavik" to "🌡️"
        )

        val FRESH_MEDICATIONS = listOf(
            listOf("Tsetirisiin (Zyrtec)", "ANTIHISTAMINE", "💊", 0L, ""),
            listOf("Loratadiin (Claritin)", "ANTIHISTAMINE", "💊", 0L, ""),
            listOf("Desloratadiin", "ANTIHISTAMINE", "💊", 0L, ""),
            listOf("Feksofenadiin", "ANTIHISTAMINE", "💊", 0L, ""),
            listOf("Mometasoonfuroaat (Nasonex)", "NASAL_SPRAY", "👃", 0L, ""),
            listOf("Flutikasoon (Flixonase)", "NASAL_SPRAY", "👃", 0L, ""),
            listOf("Olopatadiin (Patanol)", "EYE_DROPS", "👁", 0L, ""),
            listOf("Kromoglitsiinhape", "EYE_DROPS", "👁", 0L, "")
        )
    }
}
