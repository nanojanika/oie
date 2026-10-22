package ee.nano.data.repository.contract

import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.DiaryDatabase
import ee.nano.testsupport.RoomSql
import ee.nano.testsupport.testDatabaseBuilder
import ee.nano.testsupport.testDatabasePath
import ee.nano.testsupport.testDriver

class InMemoryDiaryDatabase(private val name: String = DB_NAME) {

    private lateinit var db: DiaryDatabase

    val dao: DiaryDao get() = db.diaryDao()

    suspend fun firstColumn(sql: String): List<String?> =
        RoomSql(db).rows(sql).map { it.first()?.toString() }

    fun open() {
        testDatabasePath(name)
        db = testDatabaseBuilder(name)
            .setDriver(testDriver())
            .addCallback(object : RoomDatabase.Callback() {
                override suspend fun onOpen(connection: SQLiteConnection) {
                    DiaryDatabase.createSelfSymptomMarkGuards(connection)
                    DiaryDatabase.createSelfDiaryEntryGuards(connection)
                }
            })
            .build()
    }

    fun close() = db.close()

    private companion object {
        const val DB_NAME = "pollen_diary_contract.db"
    }
}
