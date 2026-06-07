package ee.ohuseire.oie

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
}

@Database(
    entities  = [
        DiaryEntry::class,
        SymptomRecord::class,
        DiarySymptom::class,
        AllergenEntry::class,
        QuickMark::class,
        CustomIcon::class,
        SymptomMark::class
    ],
    version   = 3,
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
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .addCallback(PrepopulateCallback())
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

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
            }
        }
    }
}
