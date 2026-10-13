package ee.nano.data.local

import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room3.Room
import androidx.room3.support.getSupportWrapper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.SyncState
import ee.nano.notification.DatabaseUpdateNotice
import ee.nano.testsupport.RobolectricSdk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class Room2FileCompatibilityTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        DiaryDatabase.resetInstanceForTests()
        app = ApplicationProvider.getApplicationContext()
        app.deleteDatabase(DiaryDatabase.DATABASE_NAME)
        val file = app.getDatabasePath(DiaryDatabase.DATABASE_NAME)
        file.parentFile?.mkdirs()
        checkNotNull(javaClass.getResourceAsStream(FIXTURE)) { "missing $FIXTURE" }.use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
    }

    @After
    fun tearDown() {
        DiaryDatabase.resetInstanceForTests()
        app.deleteDatabase(DiaryDatabase.DATABASE_NAME)
    }

    @Test
    fun `the Room 2 file opens at 17 with its identity, its triggers and no migration`() {
        val db = DatabaseUpdateNotice.openOrNotify(app)
        assertSame("the database-update path opens it", DiaryDatabase.getInstance(app), db)
        val sqlite = DiaryDatabase.getInstance(app).getSupportWrapper()

        assertEquals(17, sqlite.version)
        assertEquals(listOf(listOf(42L, ROOM2_IDENTITY_17)), sqlite.rows("SELECT id, identity_hash FROM room_master_table"))
        assertEquals(
            setOf(
                "diary_entries_one_self_entry_per_date_insert", "diary_entries_one_self_entry_per_date_update",
                "symptom_marks_one_self_mark_per_date_insert", "symptom_marks_one_self_mark_per_date_update"
            ),
            sqlite.rows("SELECT name FROM sqlite_master WHERE type = 'trigger'").map { it.single() }.toSet()
        )
        assertTrue("dangling foreign keys", sqlite.rows("PRAGMA foreign_key_check").isEmpty())
        assertEquals(listOf(listOf("ok")), sqlite.rows("PRAGMA integrity_check"))
        assertTrue(File(app.getDatabasePath(DiaryDatabase.DATABASE_NAME).path + ".lck").exists())
    }

    @Test
    fun `every row the Room 2 build wrote reads back through the DAOs unchanged`() = runBlocking {
        val dao = DiaryDatabase.getInstance(app).diaryDao()

        assertEquals(
            DiaryEntry(1, "2026-05-01", TimeSlot.FULL_DAY, null, 4, "kevad '26", 1000, null, 23, SyncState.SYNCED, 1000),
            dao.getEntryById(1)
        )
        assertEquals(
            DiaryEntry(2, "2026-05-02", TimeSlot.HOURLY, 14, 3, "", 2000, "child-uid", 6, SyncState.PENDING, 2500),
            dao.getEntryById(2)
        )
        assertEquals(listOf(DiarySymptom(1, 1, 4), DiarySymptom(1, 100, null)), dao.getDiarySymptomsForEntry(1).sortedBy { it.symptomId })
        assertEquals(listOf(DiarySymptom(2, 2, 5)), dao.getDiarySymptomsForEntry(2))
        assertEquals(listOf(AllergenEntry(1, 1, "Kass", AllergenCategory.ANIMAL, 3)), dao.getAllergensForEntryOnce(1))
        assertEquals(
            listOf(QuickMark(1, "2026-05-03", TimeSlot.FULL_DAY, null, "🤧", 3000, null, 23, SyncState.PENDING, 3000)),
            dao.getQuickMarksForDate("2026-05-03", null)
        )
        assertEquals(listOf("🌼"), dao.getAllCustomIconsOnce().map { it.icon })
        assertEquals(
            listOf(SymptomMark(1, "2026-05-04", "halb päev", 4000, null, 23, SyncState.SYNCED, 4000)),
            dao.getSymptomMarksInRange("2026-05-01", "2026-05-31", null)
        )
        assertEquals(SymptomRecord(100, "Kõhuvalu", "🤢", true), dao.getAllSymptomsOnce().single { it.id == 100L })
        assertEquals(15, dao.getAllSymptomsOnce().count { !it.isCustom })
        assertEquals(
            MedicationRecord(OWN_RECORD, "Oma rohi", "5 mg", MedicationCategory.OTHER, "💊", true, null, 5000, SyncState.PENDING, 5000),
            dao.getMedicationRecord(OWN_RECORD)
        )
        assertEquals(8, dao.getAllMedicationsUnfilteredOnce().count { !it.isCustom })
        assertEquals(
            MedicationEntry(
                1, OWN_RECORD, "2026-05-01", null, MedicationStatus.ACTIVE, "hommikul", 6000, true, 1, "08:30", null,
                ReminderType.WEEKDAYS, "MON,WED", null, SyncState.SYNCED, 6000
            ),
            dao.getMedicationEntry(1)
        )
        assertEquals(
            MedicationTakenLog(1, 1, "2026-05-02", 7000, null, SyncState.PENDING, 7000),
            dao.getMedicationTakenLogById(1)
        )
        assertEquals(
            listOf(PendingRemoteCleanup(1, PendingRemoteCleanup.KIND_DIARY_ENTRY, 9, 1, null)),
            dao.observePendingRemoteCleanups().first()
        )
        assertEquals(4, dao.observePendingOutboxCount().first())
    }

    @Test
    fun `the opened file keeps refusing a second self entry and takes new rows`() = runBlocking {
        val dao = DiaryDatabase.getInstance(app).diaryDao()

        val thrown = assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { dao.insertEntry(DiaryEntry(date = "2026-05-01", notes = "second")) }
        }
        assertTrue(thrown.message.orEmpty(), DayRecordConstraints.isOneEntryPerDateViolation(thrown))

        val id = dao.insertEntry(DiaryEntry(date = "2026-05-05", notes = "uus", createdAt = 8000, syncState = SyncState.PENDING, updatedAt = 8000))
        assertNotNull(dao.getEntryById(id))
        assertEquals(3L, id)
    }

    @Test
    fun `the release build's plain Android driver opens the Room 2 file the same way`() = runBlocking {
        val db = DiaryDatabase.buildDatabase(app, DiaryDatabase.DATABASE_NAME, AndroidSQLiteDriver())
        try {
            val dao = db.diaryDao()
            assertEquals("kevad '26", dao.getEntryById(1)?.notes)
            assertEquals(4, dao.observePendingOutboxCount().first())
            assertEquals(17, db.getSupportWrapper().version)
            assertEquals(listOf(listOf(ROOM2_IDENTITY_17)), db.getSupportWrapper().rows("SELECT identity_hash FROM room_master_table"))
        } finally {
            db.close()
        }
    }

    @Test
    fun `the open re-creates guard triggers the file lost, through the Room 2 callback body`() {
        onFixture { execSQL("DROP TRIGGER diary_entries_one_self_entry_per_date_insert"); execSQL("DROP TRIGGER symptom_marks_one_self_mark_per_date_update") }

        val sqlite = DiaryDatabase.getInstance(app).getSupportWrapper()

        assertEquals(4, sqlite.rows("SELECT name FROM sqlite_master WHERE type = 'trigger'").size)
    }

    @Test
    fun `a file with a foreign identity hash is refused as needing an update and keeps its rows`() {
        onFixture { execSQL("UPDATE room_master_table SET identity_hash = 'not-this-schema'") }

        assertNull(DatabaseUpdateNotice.openOrNotify(app))
        val thrown = assertThrows(IllegalStateException::class.java) { DiaryDatabase.getInstance(app).getSupportWrapper().version }
        assertTrue(thrown.message.orEmpty(), DatabaseUpdateNotice.needsUpdate(thrown))
        DiaryDatabase.resetInstanceForTests()
        onFixture { assertEquals(2, count("SELECT id FROM diary_entries")) }
    }

    @Test
    fun `a migration that fails half way leaves the file at its old version with nothing of it applied`() {
        onFixture {
            execSQL("DROP INDEX index_quick_marks_date_target_uid")
            execSQL("DROP INDEX index_medication_entries_target_uid")
            version = 16
        }
        val failing = object : SupportMigration(16, 17) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                DiaryDatabase.MIGRATION_16_17.migrate(db)
                db.execSQL("DELETE FROM diary_entries")
                error("step failed half way")
            }
        }
        val broken = Room.databaseBuilder(app, DiaryDatabase::class.java, DiaryDatabase.DATABASE_NAME)
            .setDriver(AndroidSQLiteDriver())
            .addMigrations(failing)
            .build()
        assertThrows(IllegalStateException::class.java) { broken.getSupportWrapper().version }
        broken.close()

        onFixture {
            assertEquals(16, version)
            assertEquals(2, count("SELECT id FROM diary_entries"))
            assertEquals(0, count("SELECT name FROM sqlite_master WHERE name = 'index_quick_marks_date_target_uid'"))
        }
        assertEquals(17, DiaryDatabase.getInstance(app).getSupportWrapper().version)
        assertEquals("kevad '26", runBlocking { DiaryDatabase.getInstance(app).diaryDao().getEntryById(1)?.notes })
    }

    private fun onFixture(block: SQLiteDatabase.() -> Unit) {
        val path = app.getDatabasePath(DiaryDatabase.DATABASE_NAME).path
        SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READWRITE).use { it.block() }
    }

    private fun SQLiteDatabase.count(sql: String): Int = rawQuery(sql, null).use { it.count }

    private fun androidx.sqlite.db.SupportSQLiteDatabase.rows(sql: String): List<List<Any?>> =
        query(sql).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add((0 until c.columnCount).map { i ->
                        when (c.getType(i)) {
                            android.database.Cursor.FIELD_TYPE_NULL -> null
                            android.database.Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                            else -> c.getString(i)
                        }
                    })
                }
            }
        }

    private companion object {
        const val FIXTURE = "/room2-diary-v17/pollen_diary.db"
        const val ROOM2_IDENTITY_17 = "dfad2d6c481885a37620962afd7acfc1"
        const val OWN_RECORD = 1_000_000_000_001L
    }
}
