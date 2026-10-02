package ee.nano.data.repository.contract

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.DiaryDatabase
import org.junit.rules.ExternalResource

class InMemoryDiaryDatabase : ExternalResource() {

    private lateinit var db: DiaryDatabase

    val dao: DiaryDao get() = db.diaryDao()

    fun firstColumn(sql: String): List<String?> =
        db.openHelper.readableDatabase.query(sql).use { cursor ->
            buildList { while (cursor.moveToNext()) add(if (cursor.isNull(0)) null else cursor.getString(0)) }
        }

    override fun before() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db.openHelper.writableDatabase.let { sqlite ->
            DiaryDatabase.createSelfSymptomMarkGuards(sqlite)
            DiaryDatabase.createSelfDiaryEntryGuards(sqlite)
        }
    }

    override fun after() = db.close()
}
