package ee.nano.data.local

import android.app.Application
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.driver.SupportSQLiteConnection
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.repoFile
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class DaoIndexUsageTest {

    private lateinit var db: DiaryDatabase

    private lateinit var sqlite: SupportSQLiteDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Application>(), DiaryDatabase::class.java)
            .setDriver(AndroidSQLiteDriver())
            .addCallback(object : RoomDatabase.Callback() {
                override suspend fun onOpen(connection: SQLiteConnection) {
                    sqlite = checkNotNull((connection as? SupportSQLiteConnection)?.db) {
                        "EXPLAIN QUERY PLAN needs AndroidSQLiteDriver's own connection, not ${connection::class.qualifiedName}"
                    }
                }
            })
            .allowMainThreadQueries()
            .build()
        runBlocking { db.diaryDao().getEntryCount(null) }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `quick marks of a day, a month and a range search the date and person index`() {
        listOf("getQuickMarksForDate", "getQuickMarksForMonth", "getQuickMarksInRange").forEach { name ->
            assertSearches(DIARY_DAO, name, "quick_marks", "index_quick_marks_date_target_uid")
        }
    }

    @Test
    fun `diary dates of a month and day marks search their date and person index`() {
        assertSearches(DIARY_DAO, "getDatesWithEntries", "diary_entries", "index_diary_entries_date_target_uid")
        listOf("getSymptomMarkForDate", "getSymptomMarksInRange", "getMarkedDatesInRange").forEach { name ->
            assertSearches(DIARY_DAO, name, "symptom_marks", "index_symptom_marks_date_target_uid")
        }
    }

    @Test
    fun `a person's course lists search the person index`() {
        listOf(
            "getAllMedicationEntriesOwn", "getAllMedicationEntriesTarget",
            "getActiveMedicationEntriesOwn", "getActiveMedicationEntriesTarget"
        ).forEach { name ->
            assertSearches(MEDICATION_DAO, name, "medication_entries", "index_medication_entries_target_uid")
        }
    }

    @Test
    fun `the other per-person course reads search an index, whichever one the planner prefers`() {
        listOf(
            "getMedicationEntriesInRange", "getMedicationEntriesForDate",
            "getMedicationEntriesForMonthOwn", "getMedicationEntriesForMonthTarget",
            "getMedicationEntryByRemoteIdAndTarget", "getMedicationEntryByFlexibleId", "getMedicationEntryByMatch"
        ).forEach { name ->
            assertSearches(MEDICATION_DAO, name, "medication_entries", index = null)
        }
    }

    @Test
    fun `no DAO filters a person with the index-defeating null-tolerant form`() {
        val offenders = repoFile(DAO_DIR).listFiles().orEmpty()
            .filter { it.name.endsWith(".kt") }
            .flatMap { file ->
                val text = file.readText()
                NULL_TOLERANT.flatMap { it.findAll(text) }.map { "${file.name}:${text.lineAt(it.range.first)}" }
            }
        assertTrue("Use `target_uid IS :targetUid` instead: $offenders", offenders.isEmpty())
    }

    @Test
    fun `the guard recognises the null-tolerant form in either order and across lines`() {
        listOf(
            "target_uid = :t OR (:t IS NULL AND target_uid IS NULL)",
            "(:t IS NULL AND target_uid IS NULL) OR target_uid = :t",
            "(de.target_uid = :t OR\n            (:t IS NULL AND de.target_uid IS NULL))",
            "target_uid = :t OR (target_uid IS NULL AND :t IS NULL)"
        ).forEach { sql -> assertTrue(sql, NULL_TOLERANT.any { it.containsMatchIn(sql) }) }
        assertTrue(NULL_TOLERANT.none { it.containsMatchIn("WHERE target_uid IS :t AND date = :d") })
    }

    @Test
    fun `the plan reader takes the table or its alias in either SQLite format`() {
        val sql = "SELECT me.* FROM medication_entries me INNER JOIN x ON x.a = me.b WHERE me.c IS ?"
        assertEquals(setOf("medication_entries", "me"), namesOf("medication_entries", sql))
        assertEquals(setOf("medication_entries"), namesOf("medication_entries", "SELECT * FROM medication_entries WHERE id = ?"))
        assertEquals(setOf("medication_entries"), namesOf("medication_entries", "SELECT * FROM medication_entries e WHERE x IN (SELECT y FROM medications e)"))
        assertEquals(setOf("medication_entries", "me"), namesOf("medication_entries", "SELECT * FROM medication_entries AS me LEFT JOIN m ON 1"))
        assertEquals(listOf("me"), planSubjects("SEARCH me USING INDEX index_medication_entries_target_uid (target_uid=?)"))
        assertEquals(listOf("medication_entries", "me"), planSubjects("SEARCH TABLE medication_entries AS me USING INDEX i (a=?)"))
        assertEquals(listOf("medication_entries"), planSubjects("SCAN medication_entries"))
        assertEquals(emptyList<String>(), planSubjects("USE TEMP B-TREE FOR ORDER BY"))
    }

    private fun assertSearches(daoFile: String, function: String, table: String, index: String?) {
        val sql = querySql(daoFile, function)
        val params = PARAM.findAll(sql.replace(QUOTED, "''")).count()
        val planned = sql.replace(QUOTED) { it.value.replace(":", "\u0000") }.replace(PARAM, "?").replace("\u0000", ":")
        listOf<Any?>("x", null).forEach { value ->
            val plan = sqlite
                .query(SimpleSQLiteQuery("EXPLAIN QUERY PLAN $planned", Array(params) { value }))
                .use { c -> buildList { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("detail"))) } }
            val names = namesOf(table, sql)
            val searched = plan.filter { it.startsWith("SEARCH") && planSubjects(it).any(names::contains) }
            assertTrue(
                "$function (bound $value) should search $table${index?.let { " with $it" }.orEmpty()}, plan was $plan",
                searched.any { index == null || it.contains(index) }
            )
            assertTrue("$function (bound $value) scans $table: $plan", plan.none { it.startsWith("SCAN") && planSubjects(it).any(names::contains) })
        }
    }

    private fun namesOf(table: String, sql: String): Set<String> {
        val aliases = FROM_OR_JOIN.findAll(sql)
            .mapNotNull { m -> m.groupValues[2].takeIf { it.isNotEmpty() && it.uppercase() !in SQL_KEYWORDS }?.let { it to m.groupValues[1] } }
            .groupBy({ it.first }, { it.second })
        return setOf(table) + aliases.filterValues { tables -> tables.all { it == table } }.keys
    }

    private fun planSubjects(detail: String): List<String> =
        PLAN_SUBJECT.find(detail)?.groupValues?.drop(1)?.filter { it.isNotEmpty() }.orEmpty()

    private fun querySql(daoFile: String, function: String): String {
        val source = repoFile("$DAO_DIR/$daoFile").readText()
        val declaration = Regex("""\n\s*(suspend\s+)?fun $function\(""").findAll(source).toList()
        require(declaration.size == 1) { "expected one declaration of $function in $daoFile, found ${declaration.size}" }
        val annotation = source.substring(0, declaration.single().range.first).substringAfterLast("@Query(")
        val sql = if (annotation.trimStart().startsWith("\"\"\"")) {
            annotation.substringAfter("\"\"\"").substringBefore("\"\"\"")
        } else {
            annotation.substringAfter("\"").substringBefore("\")")
        }.trim()
        require(sql.startsWith("SELECT", ignoreCase = true)) { "$function: not a SELECT read from $daoFile: $sql" }
        return sql
    }

    private fun String.lineAt(offset: Int): Int = substring(0, offset).count { it == '\n' } + 1

    private companion object {
        const val DAO_DIR = "shared/src/commonMain/kotlin/ee/nano/data/local"
        const val DIARY_DAO = "DiaryDao.kt"
        const val MEDICATION_DAO = "MedicationDao.kt"
        val PARAM = Regex(""":\w+""")
        val QUOTED = Regex("""'[^']*'""")
        val PLAN_SUBJECT = Regex("""^(?:SEARCH|SCAN) (?:TABLE )?(\w+)(?: AS (\w+))?""")
        val FROM_OR_JOIN = Regex("""\b(?:FROM|JOIN)\s+(\w+)(?:\s+(?:AS\s+)?(\w+))?""", RegexOption.IGNORE_CASE)
        val SQL_KEYWORDS = setOf(
            "WHERE", "ON", "INNER", "LEFT", "RIGHT", "FULL", "OUTER", "CROSS", "NATURAL", "JOIN", "USING", "INDEXED", "NOT",
            "ORDER", "GROUP", "HAVING", "LIMIT", "UNION", "EXCEPT", "INTERSECT", "WINDOW", "RETURNING", "SET", "VALUES", "AND", "OR",
        )

        val NULL_TOLERANT = listOf(
            Regex("""OR\s*\(\s*:\w+\s+IS\s+NULL""", RegexOption.IGNORE_CASE),
            Regex("""IS\s+NULL\s+AND\s+:\w+\s+IS\s+NULL""", RegexOption.IGNORE_CASE),
            Regex(""":\w+\s+IS\s+NULL\s+AND\s+[\w.]+\s+IS\s+NULL\s*\)\s*OR""", RegexOption.IGNORE_CASE)
        )
    }
}
