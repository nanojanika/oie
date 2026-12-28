package ee.nano.data.local

import androidx.room3.ColumnTypeConverters
import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.execSQL
import ee.nano.domain.model.*
import kotlin.time.Clock

@Database(
    entities = [
        DiaryEntry::class,
        SymptomRecord::class,
        DiarySymptom::class,
        AllergenEntry::class,
        SymptomMark::class,
        MedicationRecord::class,
        MedicationEntry::class,
        MedicationTakenLog::class,
        PendingRemoteCleanup::class,
        SavedPollenMeasurement::class
    ],
    version = 21,
    exportSchema = true
)
@ColumnTypeConverters(DiaryConverters::class)
@ConstructedBy(DiaryDatabaseConstructor::class)
abstract class DiaryDatabase : RoomDatabase() {

    abstract fun diaryDao(): DiaryDao
    abstract fun symptomDao(): SymptomDao
    abstract fun medicationDao(): MedicationDao
    abstract fun measuredPollenDao(): MeasuredPollenDao

    companion object {
        const val DATABASE_NAME = "pollen_diary.db"

        fun buildDatabase(
            builder: RoomDatabase.Builder<DiaryDatabase>,
            driver: SQLiteDriver,
        ): DiaryDatabase =
            builder
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                    MIGRATION_11_12,
                    MIGRATION_12_13,
                    MIGRATION_13_14,
                    MIGRATION_14_15,
                    MIGRATION_15_16,
                    MIGRATION_16_17,
                    MIGRATION_17_18,
                    MIGRATION_18_19,
                    MIGRATION_19_20,
                    MIGRATION_20_21
                )
                .addCallback(PrepopulateCallback())
                .setDriver(driver)
                .build()

        @Suppress("MagicNumber")
        val MIGRATION_20_21 = object : Migration(20, 21) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("DROP TABLE IF EXISTS `quick_marks`")
                connection.execSQL("DROP TABLE IF EXISTS `custom_icons`")
                connection.execSQL("DELETE FROM `pending_remote_cleanups` WHERE `kind` = 'DELETE_QUICK_MARK'")
            }
        }

        @Suppress("MagicNumber")
        val MIGRATION_19_20 = object : Migration(19, 20) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE `symptom_marks` ADD COLUMN `marked` INTEGER NOT NULL DEFAULT 1")
            }
        }

        @Suppress("MagicNumber")
        val MIGRATION_18_19 = object : Migration(18, 19) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `measured_pollen` (`station` INTEGER NOT NULL, `indicator` INTEGER NOT NULL, " +
                        "`date` TEXT NOT NULL, `measured` TEXT NOT NULL, `value` TEXT NOT NULL, `remote_id` INTEGER, " +
                        "`saved_at` INTEGER NOT NULL, PRIMARY KEY(`station`, `indicator`, `date`))"
                )
            }
        }

        @Suppress("MagicNumber")
        val MIGRATION_17_18 = object : Migration(17, 18) {
            override suspend fun migrate(connection: SQLiteConnection) {
                AUTHORED_TABLES.forEach { table -> connection.execSQL("ALTER TABLE `$table` ADD COLUMN `author_uid` TEXT") }
            }
        }

        private val AUTHORED_TABLES = listOf("symptom_marks", "diary_entries", "medication_entries")

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_quick_marks_date_target_uid` ON `quick_marks` (`date`, `target_uid`)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_medication_entries_target_uid` ON `medication_entries` (`target_uid`)")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override suspend fun migrate(connection: SQLiteConnection) {
                OUTBOX_TABLES.forEach { (table, recordedAt) ->
                    connection.execSQL("ALTER TABLE `$table` ADD COLUMN `sync_state` TEXT NOT NULL DEFAULT 'SYNCED'")
                    connection.execSQL("ALTER TABLE `$table` ADD COLUMN `updated_at` INTEGER NOT NULL DEFAULT 0")
                    connection.execSQL("UPDATE `$table` SET `updated_at` = `$recordedAt`")
                }
            }
        }

        private val OUTBOX_TABLES = listOf(
            "diary_entries" to "created_at",
            "quick_marks" to "created_at",
            "symptom_marks" to "created_at",
            "medication_records" to "created_at",
            "medication_entries" to "created_at",
            "medication_taken_log" to "taken_at"
        )

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `pending_remote_cleanups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`kind` TEXT NOT NULL, `loser_id` INTEGER NOT NULL, `survivor_id` INTEGER NOT NULL, `target_uid` TEXT)"
                )
                collapseDuplicateDiaryEntries(connection)
                connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_diary_entries_date_target_uid` ON `diary_entries` (`date`, `target_uid`)")
                createSelfDiaryEntryGuards(connection)
                connection.execSQL(
                    "INSERT INTO pending_remote_cleanups (kind, loser_id, survivor_id, target_uid) VALUES (?, 0, 0, NULL)",
                    arrayOf<Any>(PendingRemoteCleanup.KIND_RECONCILE_SELF_MARKS)
                )
            }
        }

        private fun collapseDuplicateDiaryEntries(connection: SQLiteConnection) {
            data class Row(val id: Long, val date: String, val targetUid: String?, val notes: String, val severity: Int)
            val rows = connection.queryRows(
                "SELECT id, date, target_uid, notes, overall_severity FROM diary_entries ORDER BY date, target_uid, created_at, id"
            ) { s -> Row(s.getLong(0), s.getText(1), s.getTextOrNull(2), s.getText(3), s.getInt(4)) }
            rows.groupBy { it.date to it.targetUid }.values.filter { it.size > 1 }.forEach { group ->
                val survivor = group.first()
                val ids = group.joinToString(",") { it.id.toString() }
                connection.execSQL(
                    "UPDATE diary_entries SET notes = ?, overall_severity = ? WHERE id = ?",
                    arrayOf<Any>(DayRecordMerge.notes(group.map { it.notes }), group.maxOf { it.severity }, survivor.id)
                )

                val symptoms = connection.queryRows("SELECT diary_entry_id, symptom_id, severity FROM diary_symptoms WHERE diary_entry_id IN ($ids)") { s ->
                    DiarySymptom(s.getLong(0), s.getLong(1), s.getIntOrNull(2))
                }
                connection.execSQL("DELETE FROM diary_symptoms WHERE diary_entry_id IN ($ids)")
                DayRecordMerge.symptoms(symptoms.sortedBy { symptom -> group.indexOfFirst { it.id == symptom.diaryEntryId } }, survivor.id)
                    .forEach { connection.execSQL("INSERT INTO diary_symptoms (diary_entry_id, symptom_id, severity) VALUES (?, ?, ?)", arrayOf<Any?>(it.diaryEntryId, it.symptomId, it.severity)) }

                data class Allergen(val id: Long, val entryId: Long, val name: String, val category: String, val severity: Int)
                val allergens = connection.queryRows(
                    "SELECT id, diary_entry_id, name, category, severity FROM allergen_entries WHERE diary_entry_id IN ($ids) ORDER BY id"
                ) { s -> Allergen(s.getLong(0), s.getLong(1), s.getText(2), s.getText(3), s.getInt(4)) }
                val kept = allergens
                    .sortedBy { allergen -> group.indexOfFirst { it.id == allergen.entryId } }
                    .groupBy { it.name.trim() to it.category }
                    .map { (_, same) -> same.maxBy { it.severity } }
                val keptIds = kept.map { it.id }.toSet()
                allergens.filter { it.id !in keptIds }.forEach { connection.execSQL("DELETE FROM allergen_entries WHERE id = ?", arrayOf<Any>(it.id)) }
                kept.forEach { connection.execSQL("UPDATE allergen_entries SET diary_entry_id = ? WHERE id = ?", arrayOf<Any>(survivor.id, it.id)) }

                group.drop(1).forEach { loser ->
                    connection.execSQL("DELETE FROM diary_entries WHERE id = ?", arrayOf<Any>(loser.id))
                    connection.execSQL(
                        "INSERT INTO pending_remote_cleanups (kind, loser_id, survivor_id, target_uid) VALUES (?, ?, ?, ?)",
                        arrayOf<Any?>(PendingRemoteCleanup.KIND_DIARY_ENTRY, loser.id, survivor.id, loser.targetUid)
                    )
                }
            }
        }

        internal fun createSelfDiaryEntryGuards(connection: SQLiteConnection) {
            connection.execSQL(
                "CREATE TRIGGER IF NOT EXISTS diary_entries_one_self_entry_per_date_insert " +
                    "BEFORE INSERT ON diary_entries WHEN NEW.target_uid IS NULL " +
                    "BEGIN SELECT RAISE(ABORT, '${DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE}') " +
                    "WHERE EXISTS (SELECT 1 FROM diary_entries WHERE date = NEW.date AND target_uid IS NULL AND (NEW.id IS NULL OR id != NEW.id)); END"
            )
            connection.execSQL(
                "CREATE TRIGGER IF NOT EXISTS diary_entries_one_self_entry_per_date_update " +
                    "BEFORE UPDATE OF date, target_uid ON diary_entries WHEN NEW.target_uid IS NULL " +
                    "BEGIN SELECT RAISE(ABORT, '${DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE}') " +
                    "WHERE EXISTS (SELECT 1 FROM diary_entries WHERE date = NEW.date AND target_uid IS NULL AND id NOT IN (NEW.id, OLD.id)); END"
            )
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `diary_symptoms_new` (`diary_entry_id` INTEGER NOT NULL, " +
                        "`symptom_id` INTEGER NOT NULL, `severity` INTEGER, PRIMARY KEY(`diary_entry_id`, `symptom_id`), " +
                        "FOREIGN KEY(`diary_entry_id`) REFERENCES `diary_entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                        "FOREIGN KEY(`symptom_id`) REFERENCES `symptom_records`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                connection.execSQL(
                    "INSERT INTO diary_symptoms_new (diary_entry_id, symptom_id, severity) " +
                        "SELECT diary_entry_id, symptom_id, CASE WHEN severity BETWEEN 1 AND 5 THEN severity END FROM diary_symptoms " +
                        "WHERE diary_entry_id IN (SELECT id FROM diary_entries) AND symptom_id IN (SELECT id FROM symptom_records)"
                )
                connection.execSQL("DROP TABLE diary_symptoms")
                connection.execSQL("ALTER TABLE diary_symptoms_new RENAME TO diary_symptoms")
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_diary_symptoms_diary_entry_id` ON `diary_symptoms` (`diary_entry_id`)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_diary_symptoms_symptom_id` ON `diary_symptoms` (`symptom_id`)")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("DROP INDEX IF EXISTS index_symptom_marks_date_uid")
                connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_symptom_marks_date_target_uid ON symptom_marks (date, target_uid)")
                connection.execSQL("DROP INDEX IF EXISTS index_medication_taken_log_entry_date")
                connection.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_medication_taken_log_medication_entry_id_date ON medication_taken_log (medication_entry_id, date)"
                )
                collapseDuplicateSelfSymptomMarks(connection)
                createSelfSymptomMarkGuards(connection)
            }
        }

        private fun collapseDuplicateSelfSymptomMarks(connection: SQLiteConnection) {
            data class Row(val id: Long, val date: String, val notes: String)
            val rows = connection.queryRows(
                "SELECT id, date, notes FROM symptom_marks WHERE target_uid IS NULL ORDER BY date, created_at, id"
            ) { s -> Row(s.getLong(0), s.getText(1), s.getText(2)) }
            rows.groupBy { it.date }.values.filter { it.size > 1 }.forEach { group ->
                val survivor = group.first()
                val notes = group.map { it.notes.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
                if (notes != survivor.notes) {
                    connection.execSQL("UPDATE symptom_marks SET notes = ? WHERE id = ?", arrayOf<Any>(notes, survivor.id))
                }
                group.drop(1).forEach { connection.execSQL("DELETE FROM symptom_marks WHERE id = ?", arrayOf<Any>(it.id)) }
            }
        }

        internal fun createSelfSymptomMarkGuards(connection: SQLiteConnection) {
            connection.execSQL("DROP TRIGGER IF EXISTS symptom_marks_one_self_mark_per_date_insert")
            connection.execSQL(
                "CREATE TRIGGER IF NOT EXISTS symptom_marks_one_self_mark_per_date_insert " +
                    "BEFORE INSERT ON symptom_marks WHEN NEW.target_uid IS NULL " +
                    "BEGIN SELECT RAISE(ABORT, '${DayRecordConstraints.ONE_SELF_MARK_PER_DATE}') " +
                    "WHERE EXISTS (SELECT 1 FROM symptom_marks WHERE date = NEW.date AND target_uid IS NULL AND (NEW.id IS NULL OR id != NEW.id)); END"
            )
            connection.execSQL(
                "CREATE TRIGGER IF NOT EXISTS symptom_marks_one_self_mark_per_date_update " +
                    "BEFORE UPDATE OF date, target_uid ON symptom_marks WHEN NEW.target_uid IS NULL " +
                    "BEGIN SELECT RAISE(ABORT, '${DayRecordConstraints.ONE_SELF_MARK_PER_DATE}') " +
                    "WHERE EXISTS (SELECT 1 FROM symptom_marks WHERE date = NEW.date AND target_uid IS NULL AND id NOT IN (NEW.id, OLD.id)); END"
            )
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE diary_entries ADD COLUMN station_id INTEGER NOT NULL DEFAULT 23")
                connection.execSQL("ALTER TABLE quick_marks   ADD COLUMN station_id INTEGER NOT NULL DEFAULT 23")
                connection.execSQL("ALTER TABLE symptom_marks ADD COLUMN station_id INTEGER NOT NULL DEFAULT 23")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE medication_entries ADD COLUMN remote_id INTEGER")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE medication_records ADD COLUMN target_uid TEXT")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE diary_entries ADD COLUMN target_uid TEXT")

                connection.execSQL("ALTER TABLE quick_marks ADD COLUMN target_uid TEXT")

                connection.execSQL("ALTER TABLE symptom_marks ADD COLUMN target_uid TEXT")
                connection.execSQL("DROP INDEX IF EXISTS index_symptom_marks_date")
                connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_symptom_marks_date_uid ON symptom_marks (date, target_uid)")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override suspend fun migrate(connection: SQLiteConnection) {
                PREDEFINED_MEDICATION_RENAMES.forEach { (oldName, newName) ->
                    val survivorId = connection.queryRows(
                        "SELECT id FROM medication_records WHERE TRIM(name) = ? ORDER BY is_custom, id LIMIT 1",
                        arrayOf(newName)
                    ) { s -> s.getLong(0) }.firstOrNull()
                    if (survivorId == null) {
                        connection.execSQL(
                            "UPDATE medication_records SET name = ? WHERE name = ? AND is_custom = 0",
                            arrayOf(newName, oldName)
                        )
                    } else {
                        val misspelled = "SELECT id FROM medication_records WHERE name = ? AND is_custom = 0"
                        connection.execSQL(
                            "UPDATE medication_entries SET medication_id = ? WHERE medication_id IN ($misspelled)",
                            arrayOf<Any>(survivorId, oldName)
                        )
                        connection.execSQL("DELETE FROM medication_records WHERE id IN ($misspelled)", arrayOf(oldName))
                    }
                }
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("UPDATE symptom_records SET icon = '🗣' WHERE name_et = 'Köha' AND is_custom = 0")
                connection.execSQL("UPDATE symptom_records SET icon = '😮' WHERE name_et = 'Kurgu sügelus' AND is_custom = 0")

                val newSymptoms = listOf(
                    "Põletikuline nohu" to "🔥",
                    "Ninaverejooks" to "🩸",
                    "Palavik" to "🌡️"
                )
                newSymptoms.forEach { (name, icon) ->
                    connection.execSQL(
                        "INSERT INTO symptom_records (name_et, icon, is_custom) SELECT ?, ?, 0 " +
                            "WHERE NOT EXISTS (SELECT 1 FROM symptom_records WHERE TRIM(name_et) = ?)",
                        arrayOf(name, icon, name)
                    )
                }
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE medication_entries ADD COLUMN reminder_type TEXT NOT NULL DEFAULT 'DAYS'")
                connection.execSQL("ALTER TABLE medication_entries ADD COLUMN reminder_weekdays TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE medication_entries ADD COLUMN reminder_enabled INTEGER NOT NULL DEFAULT 0")
                connection.execSQL("ALTER TABLE medication_entries ADD COLUMN reminder_interval_days INTEGER NOT NULL DEFAULT 1")
                connection.execSQL("ALTER TABLE medication_entries ADD COLUMN reminder_time TEXT NOT NULL DEFAULT '08:00'")
                connection.execSQL("ALTER TABLE medication_entries ADD COLUMN target_uid TEXT")

                connection.execSQL("""
                    CREATE TABLE IF NOT EXISTS medication_taken_log (
                        id                   INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        medication_entry_id  INTEGER NOT NULL,
                        date                 TEXT    NOT NULL,
                        taken_at             INTEGER NOT NULL,
                        taken_by_uid         TEXT,
                        FOREIGN KEY (medication_entry_id) REFERENCES medication_entries(id) ON DELETE CASCADE
                    )
                """.trimIndent())
                connection.execSQL("CREATE INDEX IF NOT EXISTS index_medication_taken_log_medication_entry_id ON medication_taken_log (medication_entry_id)")
                connection.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_medication_taken_log_entry_date ON medication_taken_log (medication_entry_id, date)"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("""
                    CREATE TABLE IF NOT EXISTS medication_records (
                        id         INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name       TEXT    NOT NULL,
                        dosage     TEXT    NOT NULL DEFAULT '',
                        category   TEXT    NOT NULL DEFAULT 'ANTIHISTAMINE',
                        icon       TEXT    NOT NULL DEFAULT '',
                        is_custom  INTEGER NOT NULL DEFAULT 0,
                        created_at INTEGER NOT NULL
                    )
                """.trimIndent())

                connection.execSQL("""
                    CREATE TABLE IF NOT EXISTS medication_entries (
                        id            INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        medication_id INTEGER NOT NULL,
                        start_date    TEXT    NOT NULL,
                        end_date      TEXT,
                        status        TEXT    NOT NULL DEFAULT 'ACTIVE',
                        notes         TEXT    NOT NULL DEFAULT '',
                        created_at    INTEGER NOT NULL,
                        FOREIGN KEY (medication_id) REFERENCES medication_records(id) ON DELETE CASCADE
                    )
                """.trimIndent())

                connection.execSQL("CREATE INDEX IF NOT EXISTS index_medication_entries_medication_id ON medication_entries (medication_id)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS index_medication_entries_start_date ON medication_entries (start_date)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS index_medication_entries_end_date ON medication_entries (end_date)")

                val now = Clock.System.now().toEpochMilliseconds()
                PREDEFINED_MEDICATIONS.forEach { (name, category, icon) ->
                    val safeName = name.replace("'", "''")
                    val safeIcon = icon.replace("'", "''")
                    connection.execSQL(
                        "INSERT INTO medication_records (name, dosage, category, icon, is_custom, created_at) " +
                            "VALUES ('$safeName', '', '$category', '$safeIcon', 0, $now)"
                    )
                }
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("""
                    CREATE TABLE IF NOT EXISTS symptom_marks (
                        id         INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        date       TEXT    NOT NULL,
                        notes      TEXT    NOT NULL DEFAULT '',
                        created_at INTEGER NOT NULL
                    )
                """.trimIndent())

                connection.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_symptom_marks_date ON symptom_marks (date)"
                )
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("""
                    CREATE TABLE IF NOT EXISTS quick_marks (
                        id          INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        date        TEXT    NOT NULL,
                        time_slot   TEXT    NOT NULL,
                        hour        INTEGER,
                        icon        TEXT    NOT NULL,
                        created_at  INTEGER NOT NULL
                    )
                """.trimIndent())

                connection.execSQL("""
                    CREATE TABLE IF NOT EXISTS custom_icons (
                        id   INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        icon TEXT    NOT NULL
                    )
                """.trimIndent())

                connection.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_custom_icons_icon ON custom_icons (icon)"
                )
            }
        }

        private val PREDEFINED_SYMPTOMS = listOf(
            "Aevastamine"    to "🤧",
            "Nohu"           to "🤒",
            "Sügelus"        to "🫳",
            "Köha"           to "🗣",
            "Silmade punetus" to "👁",
            "Lööve"          to "🔴",
            "Hingamisraskused" to "😤",
            "Peavalu"        to "🤕",
            "Väsimus"        to "😴",
            "Kurgu sügelus"  to "😮",
            "Nina ummistus"  to "👃",
            "Pisaravool"     to "😢",
            "Põletikuline nohu" to "🔥",
            "Ninaverejooks"   to "🩸",
            "Palavik"         to "🌡️"
        )

        private val PREDEFINED_MEDICATION_RENAMES = listOf(
            "Loratadiiin (Claritin)" to "Loratadiin (Claritin)",
            "Feksofenadiiin" to "Feksofenadiin",
            "Flutikasooon (Flixonase)" to "Flutikasoon (Flixonase)"
        )

        private val PREDEFINED_MEDICATIONS = listOf(
            Triple("Tsetirisiin (Zyrtec)",        "ANTIHISTAMINE", "💊"),
            Triple("Loratadiin (Claritin)",        "ANTIHISTAMINE", "💊"),
            Triple("Desloratadiin",                "ANTIHISTAMINE", "💊"),
            Triple("Feksofenadiin",                "ANTIHISTAMINE", "💊"),
            Triple("Mometasoonfuroaat (Nasonex)",  "NASAL_SPRAY",   "👃"),
            Triple("Flutikasoon (Flixonase)",      "NASAL_SPRAY",   "👃"),
            Triple("Olopatadiin (Patanol)",        "EYE_DROPS",     "👁"),
            Triple("Kromoglitsiinhape",            "EYE_DROPS",     "👁")
        )

        internal class PrepopulateCallback : RoomDatabase.Callback() {
            override suspend fun onOpen(connection: SQLiteConnection) {
                super.onOpen(connection)
                createSelfSymptomMarkGuards(connection)
                createSelfDiaryEntryGuards(connection)
            }

            override suspend fun onCreate(connection: SQLiteConnection) {
                super.onCreate(connection)
                PREDEFINED_SYMPTOMS.forEach { (name, icon) ->
                    val safeName = name.replace("'", "''")
                    val safeIcon = icon.replace("'", "''")
                    connection.execSQL(
                        "INSERT INTO symptom_records (name_et, icon, is_custom) VALUES ('$safeName', '$safeIcon', 0)"
                    )
                }
                val now = Clock.System.now().toEpochMilliseconds()
                PREDEFINED_MEDICATIONS.forEach { (name, category, icon) ->
                    val safeName = name.replace("'", "''")
                    val safeIcon = icon.replace("'", "''")
                    connection.execSQL(
                        "INSERT INTO medication_records (name, dosage, category, icon, is_custom, created_at) " +
                            "VALUES ('$safeName', '', '$category', '$safeIcon', 0, $now)"
                    )
                }
            }
        }
    }
}

@Suppress("KotlinNoActualForExpect")
expect object DiaryDatabaseConstructor : RoomDatabaseConstructor<DiaryDatabase> {
    override fun initialize(): DiaryDatabase
}
