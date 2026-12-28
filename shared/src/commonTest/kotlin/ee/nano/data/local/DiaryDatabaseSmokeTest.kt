package ee.nano.data.local

import androidx.sqlite.SQLiteException
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.DayRecordConstraints
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.SyncState
import ee.nano.testsupport.PlatformDatabaseTest
import ee.nano.testsupport.RoomSql
import ee.nano.testsupport.testDatabaseBuilder
import ee.nano.testsupport.testDriver
import ee.nano.testsupport.testDatabasePath
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DiaryDatabaseSmokeTest : PlatformDatabaseTest() {

    private lateinit var db: DiaryDatabase
    private lateinit var dao: DiaryDao

    @BeforeTest
    fun setUp() {
        testDatabasePath(DB_NAME)
        db = DiaryDatabase.buildDatabase(testDatabaseBuilder(DB_NAME), testDriver())
        dao = db.diaryDao()
    }

    @AfterTest
    fun tearDown() = db.close()

    @Test
    fun `a fresh file opens at 21 with the schema's identity hash and the guard triggers`() = runTest {
        val sqlite = RoomSql(db)

        assertEquals(21, sqlite.version())
        assertEquals(listOf(listOf(42L, IDENTITY_21)), sqlite.rows("SELECT id, identity_hash FROM room_master_table"))
        assertEquals(
            setOf(
                "diary_entries_one_self_entry_per_date_insert", "diary_entries_one_self_entry_per_date_update",
                "symptom_marks_one_self_mark_per_date_insert", "symptom_marks_one_self_mark_per_date_update"
            ),
            sqlite.rows("SELECT name FROM sqlite_master WHERE type = 'trigger'").map { it.single() }.toSet()
        )
        assertEquals(listOf(listOf("ok")), sqlite.rows("PRAGMA integrity_check"))
    }

    @Test
    fun `a fresh install has the 15 predefined symptoms and the 8 predefined medications`() = runTest {
        val symptoms = dao.getAllSymptomsOnce()
        val medications = dao.getAllMedicationsOnce(null)

        assertEquals(15, symptoms.size)
        assertEquals(FRESH_SYMPTOMS, symptoms.sortedBy { it.id }.map { it.nameEt to it.icon })
        assertTrue(symptoms.none { it.isCustom }, "a fresh install has no custom symptom")
        assertEquals(8, medications.size)
        assertEquals(FRESH_MEDICATIONS, medications.sortedBy { it.id }.map { Triple(it.name, it.category.name, it.icon) })
        assertTrue(medications.all { !it.isCustom && it.dosage == "" && it.targetUid == null }, "predefined, undosed, nobody's own")
        assertEquals(8, dao.getAllMedicationsOnce("child-uid").size)
    }

    @Test
    fun `one diary entry for a date and a person reads back with every field`() = runTest {
        val entry = DiaryEntry(
            date = "2026-05-02",
            timeSlot = TimeSlot.HOURLY,
            hour = 14,
            overallSeverity = 3,
            notes = "kevad '26",
            createdAt = 2_000,
            targetUid = "child-uid",
            stationId = 6,
            syncState = SyncState.PENDING,
            updatedAt = 2_500
        )

        val id = dao.insertEntry(entry)

        assertTrue(id > 0L, "Room hands out the row id, but it was $id")
        assertEquals(entry.copy(id = id), dao.getEntryById(id))
        assertEquals(listOf(entry.copy(id = id)), dao.getEntriesForDate("2026-05-02", "child-uid"))
        assertEquals(emptyList<DiaryEntry>(), dao.getEntriesForDate("2026-05-02", null))
        assertEquals(1, dao.getEntryCount("child-uid"))
        assertEquals(0, dao.getEntryCount(null))
        assertEquals(
            listOf(listOf(id, "2026-05-02", "HOURLY", 14L, 3L, "kevad '26", 2_000L, "child-uid", 6L, "PENDING", 2_500L)),
            RoomSql(db).rows(
                "SELECT id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id, sync_state, updated_at " +
                    "FROM diary_entries"
            )
        )
    }

    @Test
    fun `the owner's entry takes the entity defaults and the column defaults`() = runTest {
        val id = dao.insertEntry(DiaryEntry(date = "2026-05-01", createdAt = 1_000))

        assertEquals(
            DiaryEntry(
                id = id,
                date = "2026-05-01",
                timeSlot = TimeSlot.FULL_DAY,
                hour = null,
                overallSeverity = 5,
                notes = "",
                createdAt = 1_000,
                targetUid = null,
                stationId = 23,
                syncState = SyncState.SYNCED,
                updatedAt = 0L
            ),
            dao.getEntriesForDate("2026-05-01", null).single()
        )
        assertEquals(
            listOf(listOf(id, "2026-05-01", "FULL_DAY", null, 5L, "", 1_000L, null, 23L, "SYNCED", 0L)),
            RoomSql(db).rows(
                "SELECT id, date, time_slot, hour, overall_severity, notes, created_at, target_uid, station_id, sync_state, updated_at " +
                    "FROM diary_entries"
            )
        )

        val sqlite = RoomSql(db)
        sqlite.execSQL(
            "INSERT INTO diary_entries (date, time_slot, overall_severity, notes, created_at) VALUES (?, ?, ?, ?, ?)",
            "2026-05-03",
            "FULL_DAY",
            5,
            "",
            1_500
        )

        assertEquals(
            listOf(listOf("2026-05-03", null, null, 23L, "SYNCED", 0L)),
            sqlite.rows("SELECT date, hour, target_uid, station_id, sync_state, updated_at FROM diary_entries WHERE date = ?", "2026-05-03")
        )
        val defaulted = dao.getEntriesForDate("2026-05-03", null).single()
        assertEquals(DiaryEntry(id = defaulted.id, date = "2026-05-03", createdAt = 1_500), defaulted)
    }

    @Test
    fun `a second entry of one person on one date fails as a SQLiteException naming the rule`() = runTest {
        dao.insertEntry(DiaryEntry(date = "2026-05-02", targetUid = "child-uid"))
        dao.insertEntry(DiaryEntry(date = "2026-05-02"))

        val linked = assertFailsWith<SQLiteException> { dao.insertEntry(DiaryEntry(date = "2026-05-02", targetUid = "child-uid")) }
        val own = assertFailsWith<SQLiteException> { dao.insertEntry(DiaryEntry(date = "2026-05-02")) }

        assertTrue("UNIQUE constraint failed: diary_entries" in linked.message.orEmpty(), linked.message)
        assertTrue(DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE in own.message.orEmpty(), own.message)
        assertTrue(DayRecordConstraints.isOneEntryPerDateViolation(linked))
        assertTrue(DayRecordConstraints.isOneEntryPerDateViolation(own))
        assertEquals(2, dao.getEntryCount("child-uid") + dao.getEntryCount(null))
    }

    private companion object {
        const val DB_NAME = "pollen_diary_smoke.db"

        const val IDENTITY_21 = "1ec3df7e480f345e5a2487962d1a0278"

        val FRESH_SYMPTOMS = listOf(
            "Aevastamine" to "🤧", "Nohu" to "🤒", "Sügelus" to "🫳", "Köha" to "🗣",
            "Silmade punetus" to "👁", "Lööve" to "🔴", "Hingamisraskused" to "😤", "Peavalu" to "🤕",
            "Väsimus" to "😴", "Kurgu sügelus" to "😮", "Nina ummistus" to "👃", "Pisaravool" to "😢",
            "Põletikuline nohu" to "🔥", "Ninaverejooks" to "🩸", "Palavik" to "🌡️"
        )

        val FRESH_MEDICATIONS = listOf(
            Triple("Tsetirisiin (Zyrtec)", "ANTIHISTAMINE", "💊"),
            Triple("Loratadiin (Claritin)", "ANTIHISTAMINE", "💊"),
            Triple("Desloratadiin", "ANTIHISTAMINE", "💊"),
            Triple("Feksofenadiin", "ANTIHISTAMINE", "💊"),
            Triple("Mometasoonfuroaat (Nasonex)", "NASAL_SPRAY", "👃"),
            Triple("Flutikasoon (Flixonase)", "NASAL_SPRAY", "👃"),
            Triple("Olopatadiin (Patanol)", "EYE_DROPS", "👁"),
            Triple("Kromoglitsiinhape", "EYE_DROPS", "👁")
        )
    }
}
