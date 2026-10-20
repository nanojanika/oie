package ee.nano.data.local

import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteDriver

interface DatabaseBuilderFactory {
    fun builder(name: String = DiaryDatabase.DATABASE_NAME): RoomDatabase.Builder<DiaryDatabase>

    fun driver(): SQLiteDriver
}
