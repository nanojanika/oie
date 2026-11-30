package ee.nano.quality

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NoLocationFilteringSourceTest {

    @Test
    fun `no DAO query filters records by station`() {
        val allDaos = mainKotlinFiles().filter { "@Dao" in it.readText() }
        assertTrue(
            "PUBLIC_STATION_DATA_DAOS has an entry that is no longer a DAO",
            allDaos.map { it.name }.containsAll(PUBLIC_STATION_DATA_DAOS)
        )
        val daos = allDaos.filterNot { it.name in PUBLIC_STATION_DATA_DAOS }
        assertTrue("found no @Dao sources - the assertion would be vacuous", daos.size >= 3)
        assertTrue("DiaryDao.kt was not scanned", daos.any { it.name == "DiaryDao.kt" })

        daos.forEach { dao ->
            val text = dao.readText()
            assertFalse(
                "${dao.name} mentions station_id in some case: records must never be filtered by location",
                text.contains("station_id", ignoreCase = true)
            )
            assertFalse(
                "${dao.name} takes a station parameter: records must never be filtered by location",
                Regex("""\bstation\w*\s*:""", RegexOption.IGNORE_CASE).containsMatchIn(text)
            )
        }
    }

    @Test
    fun `station_id is only ever declared or added, never used as a predicate`() {
        val mentions = mainKotlinFiles().flatMap { file ->
            file.readText().lineSequence()
                .map { it.trim() }
                .filter { it.contains("station_id", ignoreCase = true) }
                .map { file.name to it }
                .toList()
        }

        assertTrue("nothing mentions station_id - the assertion would be vacuous", mentions.isNotEmpty())

        val offenders = mentions.filterNot { (_, line) ->
            line.startsWith("@ColumnInfo(name = \"station_id\"") ||
                line.startsWith("//") ||
                line.contains("ADD COLUMN station_id")
        }

        assertEquals(
            "station_id used somewhere other than its column declaration or its migration: $offenders",
            emptyList<Pair<String, String>>(),
            offenders
        )
    }

    @Test
    fun `no Firestore query filters records by station`() {
        val offenders = mainKotlinFiles().flatMap { file ->
            Regex("""\b(where\w*|orderBy)\s*[({]\s*(FieldPath(\.of)?\()?\s*("station|([\w.]*\.)?STATION\b)""", RegexOption.IGNORE_CASE)
                .findAll(file.readText())
                .map { "${file.name}: ${it.value}" }
                .toList()
        }
        assertEquals("a Firestore query filters on a station field: $offenders", emptyList<String>(), offenders)
    }

    @Test
    fun `every comparison involving a record's station is reviewed`() {
        val comparison = Regex(
            listOf(
                """\bstationId\b\s*\)*\s*(==|!=|!in\b|\bin\b|\.equals\s*\(|\.compareTo\s*\()""",
                """(==|!=)\s*[\w.()]*\bstationId\b""",
                """\b(contains|containsKey|containsValue)\s*\([^)]*\bstationId\b""",
                """\bwhen\s*\([^)]*\bstationId\b"""
            ).joinToString("|")
        )

        val files = mainKotlinFiles()
        assertTrue("scanned too few sources - the assertion would be vacuous", files.size > 50)
        assertTrue("AnalysisDataViewModel.kt was not scanned", files.any { it.name == "AnalysisDataViewModel.kt" })

        val found = files.flatMap { file ->
            file.readText().lineSequence()
                .map { it.trim() }
                .filter { !it.startsWith("//") && !it.startsWith("*") && comparison.containsMatchIn(it) }
                .map { file.name to it }
                .toList()
        }
        val unreviewed = found.filterNot { (name, line) ->
            ALLOWED.any { (allowedFile, fragment) -> name == allowedFile && fragment in line }
        }

        assertEquals(
            "a record's station is compared somewhere not yet reviewed - the app never filters records by " +
                "location. Remove it, or add it to ALLOWED with the reason it cannot hide a record: $unreviewed",
            emptyList<Pair<String, String>>(),
            unreviewed
        )
        val stale = ALLOWED.filterNot { (allowedFile, fragment) ->
            found.any { (name, line) -> name == allowedFile && fragment in line }
        }
        assertEquals("ALLOWED has entries that no longer match anything: $stale", emptyList<Pair<String, String>>(), stale)
    }

    private companion object {
        val PUBLIC_STATION_DATA_DAOS = setOf("MeasuredPollenDao.kt")

        val ALLOWED = listOf(
            "CorrelationViewModel.kt" to "PollenStation.fromIdOrDefault(it.stationId) !in unavailableStations",
            "DiaryEntrySheet.kt" to "selected = station.id == stationId",
            "QuickMarkLocationDialog.kt" to "selected = station.id == stationId",
            "SymptomMarkNoteDialog.kt" to "selected = station.id == stationId",
            "QuickMarkLocationDialog.kt" to "if (stationId != target.stationId)"
        )
    }

    private fun mainKotlinFiles(): List<File> = productionSources().map { it.file }
}
