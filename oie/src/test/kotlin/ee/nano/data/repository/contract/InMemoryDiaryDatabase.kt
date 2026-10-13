package ee.nano.data.repository.contract

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.DiaryDatabase
import ee.nano.testsupport.RoomSql
import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource

class InMemoryDiaryDatabase : ExternalResource() {

    private lateinit var db: DiaryDatabase

    val dao: DiaryDao get() = db.diaryDao()

    fun firstColumn(sql: String): List<String?> =
        RoomSql(db).rows(sql).map { it.first()?.toString() }

    override fun before() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java)
            .setDriver(AndroidSQLiteDriver())
            .addCallback(object : RoomDatabase.Callback() {
                override suspend fun onOpen(connection: SQLiteConnection) {
                    DiaryDatabase.createSelfSymptomMarkGuards(connection)
                    DiaryDatabase.createSelfDiaryEntryGuards(connection)
                }
            })
            .allowMainThreadQueries()
            .build()
        runBlocking { db.diaryDao().getEntryCount(null) }
    }

    override fun after() = db.close()
}
