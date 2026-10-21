package ee.nano.data.local

import android.content.Context
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.AndroidSQLiteDriver

class AndroidDatabaseBuilderFactory(context: Context) : DatabaseBuilderFactory {
    private val appContext: Context = context.applicationContext

    override fun builder(name: String): RoomDatabase.Builder<DiaryDatabase> {
        val path = appContext.getDatabasePath(name).absolutePath
        return Room.databaseBuilder<DiaryDatabase>(context = appContext, name = path)
    }

    override fun driver(): SQLiteDriver = AndroidSQLiteDriver()
}
