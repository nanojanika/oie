package ee.nano.data.local

import android.content.Context
import androidx.room3.ColumnTypeConverters
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import ee.nano.BuildConfig
import ee.nano.domain.model.*

@Database(
    entities  = [
        DiaryEntry::class,
        SymptomRecord::class,
        DiarySymptom::class,
        AllergenEntry::class,
        QuickMark::class,
        CustomIcon::class,
        SymptomMark::class,
        MedicationRecord::class,
        MedicationEntry::class,
        MedicationTakenLog::class,
        PendingRemoteCleanup::class
    ],
    version   = 17,
    exportSchema = true
)
@ColumnTypeConverters(DiaryConverters::class)
abstract class DiaryDatabase : RoomDatabase() {

    abstract fun diaryDao(): DiaryDao
    abstract fun symptomDao(): SymptomDao
    abstract fun medicationDao(): MedicationDao

    companion object {
        @Volatile private var INSTANCE: DiaryDatabase? = null

        fun getInstance(context: Context): DiaryDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context).also { INSTANCE = it }
            }

        @androidx.annotation.VisibleForTesting
        fun resetInstanceForTests() {
            synchronized(this) {
                INSTANCE?.close()
                INSTANCE = null
            }
        }

        const val DATABASE_NAME = "pollen_diary.db"

        private fun productionDriver(): SQLiteDriver =
            if (BuildConfig.DEBUG) SqlLoggingDriver(AndroidSQLiteDriver()) else AndroidSQLiteDriver()

        @androidx.annotation.VisibleForTesting(otherwise = androidx.annotation.VisibleForTesting.PRIVATE)
        internal fun buildDatabase(
            context: Context,
            name: String = DATABASE_NAME,
            driver: SQLiteDriver = productionDriver(),
        ): DiaryDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                DiaryDatabase::class.java,
                name
            )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17)
            .addCallback(PrepopulateCallback())
            .setDriver(driver)
            .build()

        val MIGRATION_16_17 = object : SupportMigration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_quick_marks_date_target_uid` ON `quick_marks` (`date`, `target_uid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_medication_entries_target_uid` ON `medication_entries` (`target_uid`)")
            }
        }

        val MIGRATION_15_16 = object : SupportMigration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                OUTBOX_TABLES.forEach { (table, recordedAt) ->
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `sync_state` TEXT NOT NULL DEFAULT 'SYNCED'")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `updated_at` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("UPDATE `$table` SET `updated_at` = `$recordedAt`")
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

        val MIGRATION_14_15 = object : SupportMigration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `pending_remote_cleanups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`kind` TEXT NOT NULL, `loser_id` INTEGER NOT NULL, `survivor_id` INTEGER NOT NULL, `target_uid` TEXT)"
                )
                collapseDuplicateDiaryEntries(db)
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_diary_entries_date_target_uid` ON `diary_entries` (`date`, `target_uid`)")
                createSelfDiaryEntryGuards(db)
                db.execSQL(
                    "INSERT INTO pending_remote_cleanups (kind, loser_id, survivor_id, target_uid) VALUES (?, 0, 0, NULL)",
                    arrayOf<Any>(PendingRemoteCleanup.KIND_RECONCILE_SELF_MARKS)
                )
            }
        }

        private fun collapseDuplicateDiaryEntries(db: SupportSQLiteDatabase) {
            data class Row(val id: Long, val date: String, val targetUid: String?, val notes: String, val severity: Int)
            val rows = db.query(
                "SELECT id, date, target_uid, notes, overall_severity FROM diary_entries ORDER BY date, target_uid, created_at, id"
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(Row(c.getLong(0), c.getString(1), if (c.isNull(2)) null else c.getString(2), c.getString(3), c.getInt(4)))
                    }
                }
            }
            rows.groupBy { it.date to it.targetUid }.values.filter { it.size > 1 }.forEach { group ->
                val survivor = group.first()
                val ids = group.joinToString(",") { it.id.toString() }
                db.execSQL(
                    "UPDATE diary_entries SET notes = ?, overall_severity = ? WHERE id = ?",
                    arrayOf<Any>(DayRecordMerge.notes(group.map { it.notes }), group.maxOf { it.severity }, survivor.id)
                )

                val symptoms = db.query("SELECT diary_entry_id, symptom_id, severity FROM diary_symptoms WHERE diary_entry_id IN ($ids)").use { c ->
                    buildList { while (c.moveToNext()) add(DiarySymptom(c.getLong(0), c.getLong(1), if (c.isNull(2)) null else c.getInt(2))) }
                }
                db.execSQL("DELETE FROM diary_symptoms WHERE diary_entry_id IN ($ids)")
                DayRecordMerge.symptoms(symptoms.sortedBy { symptom -> group.indexOfFirst { it.id == symptom.diaryEntryId } }, survivor.id)
                    .forEach { db.execSQL("INSERT INTO diary_symptoms (diary_entry_id, symptom_id, severity) VALUES (?, ?, ?)", arrayOf<Any?>(it.diaryEntryId, it.symptomId, it.severity)) }

                data class Allergen(val id: Long, val entryId: Long, val name: String, val category: String, val severity: Int)
                val allergens = db.query(
                    "SELECT id, diary_entry_id, name, category, severity FROM allergen_entries WHERE diary_entry_id IN ($ids) ORDER BY id"
                ).use { c ->
                    buildList { while (c.moveToNext()) add(Allergen(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3), c.getInt(4))) }
                }
                val kept = allergens
                    .sortedBy { allergen -> group.indexOfFirst { it.id == allergen.entryId } }
                    .groupBy { it.name.trim() to it.category }
                    .map { (_, same) -> same.maxBy { it.severity } }
                val keptIds = kept.map { it.id }.toSet()
                allergens.filter { it.id !in keptIds }.forEach { db.execSQL("DELETE FROM allergen_entries WHERE id = ?", arrayOf<Any>(it.id)) }
                kept.forEach { db.execSQL("UPDATE allergen_entries SET diary_entry_id = ? WHERE id = ?", arrayOf<Any>(survivor.id, it.id)) }

                group.drop(1).forEach { loser ->
                    db.execSQL("DELETE FROM diary_entries WHERE id = ?", arrayOf<Any>(loser.id))
                    db.execSQL(
                        "INSERT INTO pending_remote_cleanups (kind, loser_id, survivor_id, target_uid) VALUES (?, ?, ?, ?)",
                        arrayOf<Any?>(PendingRemoteCleanup.KIND_DIARY_ENTRY, loser.id, survivor.id, loser.targetUid)
                    )
                }
            }
        }

        internal fun createSelfDiaryEntryGuards(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS diary_entries_one_self_entry_per_date_insert " +
                    "BEFORE INSERT ON diary_entries WHEN NEW.target_uid IS NULL " +
                    "BEGIN SELECT RAISE(ABORT, '${DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE}') " +
                    "WHERE EXISTS (SELECT 1 FROM diary_entries WHERE date = NEW.date AND target_uid IS NULL AND (NEW.id IS NULL OR id != NEW.id)); END"
            )
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS diary_entries_one_self_entry_per_date_update " +
                    "BEFORE UPDATE OF date, target_uid ON diary_entries WHEN NEW.target_uid IS NULL " +
                    "BEGIN SELECT RAISE(ABORT, '${DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE}') " +
                    "WHERE EXISTS (SELECT 1 FROM diary_entries WHERE date = NEW.date AND target_uid IS NULL AND id NOT IN (NEW.id, OLD.id)); END"
            )
        }

        val MIGRATION_13_14 = object : SupportMigration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `diary_symptoms_new` (`diary_entry_id` INTEGER NOT NULL, " +
                        "`symptom_id` INTEGER NOT NULL, `severity` INTEGER, PRIMARY KEY(`diary_entry_id`, `symptom_id`), " +
                        "FOREIGN KEY(`diary_entry_id`) REFERENCES `diary_entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                        "FOREIGN KEY(`symptom_id`) REFERENCES `symptom_records`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "INSERT INTO diary_symptoms_new (diary_entry_id, symptom_id, severity) " +
                        "SELECT diary_entry_id, symptom_id, CASE WHEN severity BETWEEN 1 AND 5 THEN severity END FROM diary_symptoms " +
                        "WHERE diary_entry_id IN (SELECT id FROM diary_entries) AND symptom_id IN (SELECT id FROM symptom_records)"
                )
                db.execSQL("DROP TABLE diary_symptoms")
                db.execSQL("ALTER TABLE diary_symptoms_new RENAME TO diary_symptoms")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_diary_symptoms_diary_entry_id` ON `diary_symptoms` (`diary_entry_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_diary_symptoms_symptom_id` ON `diary_symptoms` (`symptom_id`)")
            }
        }

        val MIGRATION_12_13 = object : SupportMigration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP INDEX IF EXISTS index_symptom_marks_date_uid")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_symptom_marks_date_target_uid ON symptom_marks (date, target_uid)")
                db.execSQL("DROP INDEX IF EXISTS index_medication_taken_log_entry_date")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_medication_taken_log_medication_entry_id_date ON medication_taken_log (medication_entry_id, date)")
                collapseDuplicateSelfSymptomMarks(db)
                createSelfSymptomMarkGuards(db)
            }
        }

        private fun collapseDuplicateSelfSymptomMarks(db: SupportSQLiteDatabase) {
            data class Row(val id: Long, val date: String, val notes: String)
            val rows = db.query(
                "SELECT id, date, notes FROM symptom_marks WHERE target_uid IS NULL ORDER BY date, created_at, id"
            ).use { c ->
                buildList { while (c.moveToNext()) add(Row(c.getLong(0), c.getString(1), c.getString(2))) }
            }
            rows.groupBy { it.date }.values.filter { it.size > 1 }.forEach { group ->
                val survivor = group.first()
                val notes = group.map { it.notes.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
                if (notes != survivor.notes) {
                    db.execSQL("UPDATE symptom_marks SET notes = ? WHERE id = ?", arrayOf<Any>(notes, survivor.id))
                }
                group.drop(1).forEach { db.execSQL("DELETE FROM symptom_marks WHERE id = ?", arrayOf<Any>(it.id)) }
            }
        }

        internal fun createSelfSymptomMarkGuards(db: SupportSQLiteDatabase) {
            db.execSQL("DROP TRIGGER IF EXISTS symptom_marks_one_self_mark_per_date_insert")
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS symptom_marks_one_self_mark_per_date_insert " +
                    "BEFORE INSERT ON symptom_marks WHEN NEW.target_uid IS NULL " +
                    "BEGIN SELECT RAISE(ABORT, '${DayRecordConstraints.ONE_SELF_MARK_PER_DATE}') " +
                    "WHERE EXISTS (SELECT 1 FROM symptom_marks WHERE date = NEW.date AND target_uid IS NULL AND (NEW.id IS NULL OR id != NEW.id)); END"
            )
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS symptom_marks_one_self_mark_per_date_update " +
                    "BEFORE UPDATE OF date, target_uid ON symptom_marks WHEN NEW.target_uid IS NULL " +
                    "BEGIN SELECT RAISE(ABORT, '${DayRecordConstraints.ONE_SELF_MARK_PER_DATE}') " +
                    "WHERE EXISTS (SELECT 1 FROM symptom_marks WHERE date = NEW.date AND target_uid IS NULL AND id NOT IN (NEW.id, OLD.id)); END"
            )
        }

        val MIGRATION_11_12 = object : SupportMigration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE diary_entries ADD COLUMN station_id INTEGER NOT NULL DEFAULT 23")
                db.execSQL("ALTER TABLE quick_marks   ADD COLUMN station_id INTEGER NOT NULL DEFAULT 23")
                db.execSQL("ALTER TABLE symptom_marks ADD COLUMN station_id INTEGER NOT NULL DEFAULT 23")
            }
        }

        val MIGRATION_10_11 = object : SupportMigration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medication_entries ADD COLUMN remote_id INTEGER")
            }
        }

        val MIGRATION_9_10 = object : SupportMigration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medication_records ADD COLUMN target_uid TEXT")
            }
        }

        val MIGRATION_8_9 = object : SupportMigration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE diary_entries ADD COLUMN target_uid TEXT")

                db.execSQL("ALTER TABLE quick_marks ADD COLUMN target_uid TEXT")

                db.execSQL("ALTER TABLE symptom_marks ADD COLUMN target_uid TEXT")
                db.execSQL("DROP INDEX IF EXISTS index_symptom_marks_date")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_symptom_marks_date_uid ON symptom_marks (date, target_uid)")
            }
        }

        val MIGRATION_7_8 = object : SupportMigration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                PREDEFINED_MEDICATION_RENAMES.forEach { (oldName, newName) ->
                    val survivorId = db.query(
                        "SELECT id FROM medication_records WHERE TRIM(name) = ? ORDER BY is_custom, id LIMIT 1",
                        arrayOf(newName)
                    ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }
                    if (survivorId == null) {
                        db.execSQL(
                            "UPDATE medication_records SET name = ? WHERE name = ? AND is_custom = 0",
                            arrayOf(newName, oldName)
                        )
                    } else {
                        val misspelled = "SELECT id FROM medication_records WHERE name = ? AND is_custom = 0"
                        db.execSQL(
                            "UPDATE medication_entries SET medication_id = ? WHERE medication_id IN ($misspelled)",
                            arrayOf<Any>(survivorId, oldName)
                        )
                        db.execSQL("DELETE FROM medication_records WHERE id IN ($misspelled)", arrayOf(oldName))
                    }
                }
            }
        }

        val MIGRATION_6_7 = object : SupportMigration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE symptom_records SET icon = '🗣' WHERE name_et = 'Köha' AND is_custom = 0")
                db.execSQL("UPDATE symptom_records SET icon = '😮' WHERE name_et = 'Kurgu sügelus' AND is_custom = 0")

                val newSymptoms = listOf(
                    "Põletikuline nohu" to "🔥",
                    "Ninaverejooks" to "🩸",
                    "Palavik" to "🌡️"
                )
                newSymptoms.forEach { (name, icon) ->
                    db.execSQL(
                        "INSERT INTO symptom_records (name_et, icon, is_custom) SELECT ?, ?, 0 " +
                        "WHERE NOT EXISTS (SELECT 1 FROM symptom_records WHERE TRIM(name_et) = ?)",
                        arrayOf(name, icon, name)
                    )
                }
            }
        }

        val MIGRATION_5_6 = object : SupportMigration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medication_entries ADD COLUMN reminder_type TEXT NOT NULL DEFAULT 'DAYS'")
                db.execSQL("ALTER TABLE medication_entries ADD COLUMN reminder_weekdays TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_4_5 = object : SupportMigration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medication_entries ADD COLUMN reminder_enabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE medication_entries ADD COLUMN reminder_interval_days INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE medication_entries ADD COLUMN reminder_time TEXT NOT NULL DEFAULT '08:00'")
                db.execSQL("ALTER TABLE medication_entries ADD COLUMN target_uid TEXT")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS medication_taken_log (
                        id                   INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        medication_entry_id  INTEGER NOT NULL,
                        date                 TEXT    NOT NULL,
                        taken_at             INTEGER NOT NULL,
                        taken_by_uid         TEXT,
                        FOREIGN KEY (medication_entry_id) REFERENCES medication_entries(id) ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_medication_taken_log_medication_entry_id ON medication_taken_log (medication_entry_id)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_medication_taken_log_entry_date ON medication_taken_log (medication_entry_id, date)")
            }
        }

        val MIGRATION_3_4 = object : SupportMigration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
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

                db.execSQL("""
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

                db.execSQL("CREATE INDEX IF NOT EXISTS index_medication_entries_medication_id ON medication_entries (medication_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_medication_entries_start_date ON medication_entries (start_date)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_medication_entries_end_date ON medication_entries (end_date)")

                val now = System.currentTimeMillis()
                PREDEFINED_MEDICATIONS.forEach { (name, category, icon) ->
                    val safeName = name.replace("'", "''")
                    val safeIcon = icon.replace("'", "''")
                    db.execSQL(
                        "INSERT INTO medication_records (name, dosage, category, icon, is_custom, created_at) " +
                        "VALUES ('$safeName', '', '$category', '$safeIcon', 0, $now)"
                    )
                }
            }
        }

        val MIGRATION_2_3 = object : SupportMigration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS symptom_marks (
                        id         INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        date       TEXT    NOT NULL,
                        notes      TEXT    NOT NULL DEFAULT '',
                        created_at INTEGER NOT NULL
                    )
                """.trimIndent())

                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_symptom_marks_date ON symptom_marks (date)"
                )
            }
        }

        val MIGRATION_1_2 = object : SupportMigration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS quick_marks (
                        id          INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        date        TEXT    NOT NULL,
                        time_slot   TEXT    NOT NULL,
                        hour        INTEGER,
                        icon        TEXT    NOT NULL,
                        created_at  INTEGER NOT NULL
                    )
                """.trimIndent())

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS custom_icons (
                        id   INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        icon TEXT    NOT NULL
                    )
                """.trimIndent())

                db.execSQL(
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

        internal class PrepopulateCallback : SupportCallback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                createSelfSymptomMarkGuards(db)
                createSelfDiaryEntryGuards(db)
            }

            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                PREDEFINED_SYMPTOMS.forEach { (name, icon) ->
                    val safeName = name.replace("'", "''")
                    val safeIcon = icon.replace("'", "''")
                    db.execSQL(
                        "INSERT INTO symptom_records (name_et, icon, is_custom) VALUES ('$safeName', '$safeIcon', 0)"
                    )
                }
                val now = System.currentTimeMillis()
                PREDEFINED_MEDICATIONS.forEach { (name, category, icon) ->
                    val safeName = name.replace("'", "''")
                    val safeIcon = icon.replace("'", "''")
                    db.execSQL(
                        "INSERT INTO medication_records (name, dosage, category, icon, is_custom, created_at) " +
                        "VALUES ('$safeName', '', '$category', '$safeIcon', 0, $now)"
                    )
                }
            }
        }
    }
}
