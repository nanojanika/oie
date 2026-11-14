package ee.nano.data.local

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import ee.nano.testsupport.PlatformDatabaseTest
import ee.nano.testsupport.RoomSql
import ee.nano.testsupport.testDatabaseBuilder
import ee.nano.testsupport.testDatabasePath
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class BundledDriverSmokeTest : PlatformDatabaseTest() {

    @Test
    fun `the bundled driver opens a fresh file at 18 with the schema's identity hash and catalog`() = runTest {
        testDatabasePath(DB_NAME)
        val db = DiaryDatabase.buildDatabase(testDatabaseBuilder(DB_NAME), BundledSQLiteDriver())
        try {
            val sqlite = RoomSql(db)
            assertEquals(18, sqlite.version())
            assertEquals(
                listOf(listOf(42L, "36c3d7e9c408a122fbc8ff8da610e000")),
                sqlite.rows("SELECT id, identity_hash FROM room_master_table")
            )
            assertEquals(4, sqlite.rows("SELECT name FROM sqlite_master WHERE type = 'trigger'").size)
            assertEquals(15, db.diaryDao().getAllSymptomsOnce().size)
            assertEquals(8, db.diaryDao().getAllMedicationsOnce(null).size)
        } finally {
            db.close()
        }
    }

    private companion object {
        const val DB_NAME = "pollen_diary_bundled.db"
    }
}
