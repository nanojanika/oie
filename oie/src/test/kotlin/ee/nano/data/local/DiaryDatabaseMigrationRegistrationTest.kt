package ee.nano.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DiaryDatabaseMigrationRegistrationTest {

    private val source by lazy {
        projectFile("oie/src/main/kotlin/ee/nano/data/local/DiaryDatabase.kt").readText()
    }

    private val registrationLine by lazy {
        source.lineSequence().first { it.contains(".addMigrations(") }
    }

    private val declaredVersion by lazy {
        val annotation = source.substringAfter("@Database(").substringBefore("\n)")
        Regex("""version\s*=\s*(\d+)""").find(annotation)
            ?.groupValues?.get(1)?.toInt()
            ?: error("No version found in the @Database annotation")
    }

    @Test
    fun `every declared migration is registered on the database builder`() {
        val declared = Regex("""val (MIGRATION_\d+_\d+)\s*=\s*object\s*:\s*Migration""")
            .findAll(source)
            .map { it.groupValues[1] }
            .toList()

        assertTrue("No migrations found — the parse is wrong, not the code", declared.isNotEmpty())

        declared.forEach { name ->
            assertTrue(
                "$name is declared but never passed to addMigrations(...). Room would find no " +
                    "migration path and every device upgrading through that step would crash at " +
                    "database open.",
                registrationLine.contains(name)
            )
        }
    }

    @Test
    fun `the declared schema version matches the newest registered migration`() {
        val version = declaredVersion
        val highestMigrationTarget = Regex("""val MIGRATION_\d+_(\d+)\s*=\s*object\s*:\s*Migration""")
            .findAll(source)
            .map { it.groupValues[1].toInt() }
            .max()

        assertEquals(
            "Schema version $version has no migration ending at it. Any device on an older " +
                "version would crash at database open.",
            version,
            highestMigrationTarget
        )
    }

    @Test
    fun `the database builder has no destructive migration fallback`() {
        val builder = source.substringAfter("Room.databaseBuilder(").substringBefore(".build()")

        assertTrue(
            "No addMigrations(...) in the builder — the parse is wrong, not the code",
            builder.contains(".addMigrations(")
        )
        assertTrue(
            "The DiaryDatabase builder must not call any fallbackToDestructiveMigration variant. " +
                "The Room database is the only copy of most users' health history; a missing " +
                "migration must fail loudly at open, not silently drop every table.",
            !builder.contains("fallbackToDestructiveMigration")
        )
    }

    @Test
    fun `the declared migrations form a contiguous chain from version 1 to the schema version`() {
        val steps = Regex("""val MIGRATION_(\d+)_(\d+)\s*=\s*object\s*:\s*Migration\(\s*(\d+)\s*,\s*(\d+)\s*\)""")
            .findAll(source)
            .map { match ->
                val (nameFrom, nameTo, from, to) = match.destructured
                assertEquals(
                    "MIGRATION_${nameFrom}_$nameTo is named for a different step than Migration($from, $to)",
                    "$nameFrom->$nameTo",
                    "$from->$to"
                )
                from.toInt() to to.toInt()
            }
            .toList()

        assertTrue("No migrations found — the parse is wrong, not the code", steps.isNotEmpty())

        steps.forEach { (from, to) ->
            assertEquals(
                "Migration $from→$to skips a version; each step must go up by exactly one",
                from + 1,
                to
            )
        }

        val version = declaredVersion
        val froms = steps.map { it.first }
        val duplicated = froms.groupBy { it }.filterValues { it.size > 1 }.keys
        val expected = (1 until version).toList()
        assertEquals(
            "Every step from 1→2 to ${version - 1}→$version must be declared exactly once. " +
                "Missing: ${expected - froms.toSet()}, duplicated: $duplicated. " +
                "A device on a version with no path would crash at database open.",
            expected,
            froms.sorted()
        )
    }

    @Test
    fun `a schema snapshot is checked in for every version a migration can reach`() {
        assertTrue(
            "exportSchema must stay true — without it no snapshot is written and no future " +
                "migration can be tested against a real database of the previous version.",
            source.contains("exportSchema = true")
        )

        val schemaDir = projectFile("oie/schemas/ee.nano.data.local.DiaryDatabase")
        val present = schemaDir.listFiles().orEmpty().map { it.name }.toSet()
        val version = declaredVersion

        listOf(version - 1, version).forEach { v ->
            assertTrue(
                "oie/schemas/ee.nano.data.local.DiaryDatabase/$v.json is missing. " +
                    "Present: ${present.sorted()}",
                "$v.json" in present
            )
        }
    }

    @Test
    fun `the station_id backfill is a literal, not a runtime lookup`() {
        val migration = source.substringAfter("val MIGRATION_11_12").substringBefore("val MIGRATION_10_11")

        listOf("diary_entries", "quick_marks", "symptom_marks").forEach { table ->
            assertTrue(
                "MIGRATION_11_12 must add station_id to $table as NOT NULL DEFAULT 23",
                migration.contains(Regex("""ALTER TABLE $table\s+ADD COLUMN station_id INTEGER NOT NULL DEFAULT 23"""))
            )
        }

        val executedSql = migration.lineSequence()
            .filter { it.contains("execSQL") }
            .joinToString("\n")

        assertTrue(
            "The backfill must not read OieStation at migration time. A migration is a " +
                "historical record: it must produce the same result forever, even if the enum " +
                "is reordered or Tallinn stops being DEFAULT.",
            !executedSql.contains("OieStation")
        )
    }

    private fun projectFile(relativePath: String): File {
        var dir = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("Could not locate the project root from ${File("").absolutePath}")
        }
        return File(dir, relativePath)
    }
}
