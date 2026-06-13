package ee.nano

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class DiaryConverters {
    @TypeConverter fun timeSlotToString(v: TimeSlot): String = v.name
    @TypeConverter fun stringToTimeSlot(v: String): TimeSlot = TimeSlot.valueOf(v)

    @TypeConverter fun allergenCategoryToString(v: AllergenCategory): String = v.name
    @TypeConverter fun stringToAllergenCategory(v: String): AllergenCategory = AllergenCategory.valueOf(v)

    @TypeConverter fun medicationCategoryToString(v: MedicationCategory): String = v.name
    @TypeConverter fun stringToMedicationCategory(v: String): MedicationCategory = MedicationCategory.valueOf(v)

    @TypeConverter fun medicationStatusToString(v: MedicationStatus): String = v.name
    @TypeConverter fun stringToMedicationStatus(v: String): MedicationStatus = MedicationStatus.valueOf(v)

    @TypeConverter fun reminderTypeToString(v: ReminderType): String = v.name
    @TypeConverter fun stringToReminderType(v: String): ReminderType =
        ReminderType.entries.firstOrNull { it.name == v } ?: ReminderType.DAYS
}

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
        MedicationTakenLog::class
    ],
    version   = 6,
    exportSchema = false
)
@TypeConverters(DiaryConverters::class)
abstract class DiaryDatabase : RoomDatabase() {

    abstract fun diaryDao(): DiaryDao

    companion object {
        @Volatile private var INSTANCE: DiaryDatabase? = null

        fun getInstance(context: Context): DiaryDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context).also { INSTANCE = it }
            }

        private fun buildDatabase(context: Context): DiaryDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                DiaryDatabase::class.java,
                "oie_diary.db"
            )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
            .addCallback(PrepopulateCallback())
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE medication_entries ADD COLUMN reminder_type TEXT NOT NULL DEFAULT 'DAYS'")
                db.execSQL("ALTER TABLE medication_entries ADD COLUMN reminder_weekdays TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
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

        val MIGRATION_3_4 = object : Migration(3, 4) {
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

        val MIGRATION_2_3 = object : Migration(2, 3) {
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

        val MIGRATION_1_2 = object : Migration(1, 2) {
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
            "Köha"           to "😮",
            "Silmade punetus" to "👁",
            "Lööve"          to "🔴",
            "Hingamisraskused" to "😤",
            "Peavalu"        to "🤕",
            "Väsimus"        to "😴",
            "Kurgu sügelus"  to "🗣",
            "Nina ummistus"  to "👃",
            "Pisaravool"     to "😢"
        )

        private val PREDEFINED_MEDICATIONS = listOf(
            Triple("Tsetirisiin (Zyrtec)",        "ANTIHISTAMINE", "💊"),
            Triple("Loratadiiin (Claritin)",       "ANTIHISTAMINE", "💊"),
            Triple("Desloratadiin",                "ANTIHISTAMINE", "💊"),
            Triple("Feksofenadiiin",               "ANTIHISTAMINE", "💊"),
            Triple("Mometasoonfuroaat (Nasonex)",  "NASAL_SPRAY",   "👃"),
            Triple("Flutikasooon (Flixonase)",     "NASAL_SPRAY",   "👃"),
            Triple("Olopatadiin (Patanol)",        "EYE_DROPS",     "👁"),
            Triple("Kromoglitsiinhape",            "EYE_DROPS",     "👁")
        )

        private class PrepopulateCallback : Callback() {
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
