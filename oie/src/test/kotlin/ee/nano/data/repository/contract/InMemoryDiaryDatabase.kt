package ee.nano.data.repository.contract

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.SupportCallback
import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource

class InMemoryDiaryDatabase : ExternalResource() {

    private lateinit var db: DiaryDatabase

    private lateinit var sqlite: SupportSQLiteDatabase

    val dao: DiaryDao get() = db.diaryDao()

    fun firstColumn(sql: String): List<String?> =
        sqlite.query(sql).use { cursor ->
            buildList { while (cursor.moveToNext()) add(if (cursor.isNull(0)) null else cursor.getString(0)) }
        }

    override fun before() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java)
            .setDriver(AndroidSQLiteDriver())
            .addCallback(object : SupportCallback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    sqlite = db
                    DiaryDatabase.createSelfSymptomMarkGuards(db)
                    DiaryDatabase.createSelfDiaryEntryGuards(db)
                }
            })
            .allowMainThreadQueries()
            .build()
        runBlocking { db.diaryDao().getEntryCount(null) }
    }

    override fun after() = db.close()
}
