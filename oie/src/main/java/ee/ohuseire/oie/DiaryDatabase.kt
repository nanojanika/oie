package ee.ohuseire.oie

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase

class DiaryConverters {
    @TypeConverter fun timeSlotToString(v: TimeSlot): String = v.name
    @TypeConverter fun stringToTimeSlot(v: String): TimeSlot = TimeSlot.valueOf(v)

    @TypeConverter fun allergenCategoryToString(v: AllergenCategory): String = v.name
    @TypeConverter fun stringToAllergenCategory(v: String): AllergenCategory = AllergenCategory.valueOf(v)
}

@Database(
    entities  = [DiaryEntry::class, SymptomRecord::class, DiarySymptom::class, AllergenEntry::class],
    version   = 1,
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
            .addCallback(PrepopulateCallback())
            .build()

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
