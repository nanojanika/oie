package ee.nano.util

import ee.nano.util.strings.*
import org.junit.Assert.assertTrue
import org.junit.Test
import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import java.io.File

class AppStringsKeyUsageTest {

    private val definedKeys: Set<String> = listOf(
        NavStrings,
        ForecastStrings,
        PollenStrings,
        DiaryStrings,
        MedicationStrings,
        AnalysisStrings,
        SettingsStrings,
        CommonStrings,
        NotificationStrings,
        EffectivenessStrings, OverlapFilterStrings
    ).flatMap { it.keys }.toSet()

    private val literalKeyCall = Regex("""AppStrings\.(?:get|getPlural)\(\s*"([^"\\]*)"\s*[,)]""")

    private val enumEntryKey = Regex("""\b[A-Z][A-Z0-9_]*\(\s*"([a-z][a-z0-9_]*(?:\.[a-z0-9_]+)+)"""")

    private val keyHolder = Regex("""\b\w*Key\s*(?::\s*String\??\s*)?=\s*"([a-z][a-z0-9_]*(?:\.[a-z0-9_]+)+)"""")

    private val templatedKeyCall = Regex("""AppStrings\.(?:get|getPlural)\(\s*"([^"\\$]*)\$""")

    @Test
    fun `every key held for a later lookup is defined in a string map`() {
        var enumHits = 0
        var holderHits = 0
        val missing = sources().flatMap { (file, text) ->
            (enumEntryKey.findAll(text).onEach { enumHits++ } + keyHolder.findAll(text).onEach { holderHits++ })
                .filterNot { it.groupValues[1] in definedKeys }
                .map { "${it.groupValues[1]} at ${file.name}:${lineOf(text, it)}" }
                .toList()
        }

        assertTrue("No enum-entry keys found; the enumEntryKey pattern is probably broken", enumHits > 0)
        assertTrue("No …Key holders found; the keyHolder pattern is probably broken", holderHits > 0)
        assertTrue("Keys held in code but defined in no string map:\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    @Test
    fun `every templated key prefix matches at least one defined key`() {
        var checked = 0
        val orphaned = sources().flatMap { (file, text) ->
            templatedKeyCall.findAll(text)
                .onEach { checked++ }
                .filterNot { match ->
                    val prefix = match.groupValues[1]
                    prefix.count { it == '.' } >= 2 && definedKeys.any { it.startsWith(prefix) }
                }
                .map { "${it.groupValues[1]}… at ${file.name}:${lineOf(text, it)}" }
                .toList()
        }

        assertTrue("Scan found no templated keys; the pattern is probably broken", checked > 0)
        assertTrue("Templated keys whose prefix no defined key has:\n" + orphaned.joinToString("\n"), orphaned.isEmpty())
    }

    private val dottedLiteral = Regex(""""([a-z][a-z0-9_]*(?:\.[a-z0-9_]+)+)"""")

    @Test
    fun `every dotted literal in a string-key namespace is defined`() {
        val namespaces = definedKeys.map { it.substringBefore('.') }.toSet()
        var checked = 0
        val missing = sources().flatMap { (file, text) ->
            dottedLiteral.findAll(text)
                .filter { it.groupValues[1].substringBefore('.') in namespaces }
                .onEach { checked++ }
                .filterNot { it.groupValues[1] in definedKeys || it.groupValues[1].plural() in definedKeys }
                .map { "${it.groupValues[1]} at ${file.name}:${lineOf(text, it)}" }
                .toList()
        }

        assertTrue("Scan found no namespaced literals; the pattern is probably broken", checked > 100)
        assertTrue("Namespaced literals defined in no string map:\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    private val builtKeySuffixes = mapOf(
        "forecast.species." to setOf("alder", "birch", "grass", "mugwort")
    )

    private val templatedLiteral = Regex(""""([a-z][a-z0-9_]*(?:\.[a-z0-9_]*)*)\$""")

    @Test
    fun `every defined key is read by the app`() {
        val code = sources()
            .filterNot { (file, _) -> "/util/strings/" in file.invariantSeparatorsPath }
            .joinToString("\n") { (_, text) -> kotlinWithoutComments(text) }
        val namespaces = definedKeys.map { it.substringBefore('.') }.toSet()
        val prefixes = templatedLiteral.findAll(code).map { it.groupValues[1] }
            .filter { it.substringBefore('.') in namespaces }
            .toSet()
        val unpinned = prefixes.filterNot { it.endsWith('.') && it.count { c -> c == '.' } >= 2 && it in builtKeySuffixes }
        assertTrue(
            "Keys built from these prefixes; pin each with the suffixes its builder can produce in builtKeySuffixes:\n" +
                unpinned.joinToString("\n"),
            unpinned.isEmpty()
        )
        val builtKeys = prefixes.flatMap { prefix -> builtKeySuffixes.getValue(prefix).map { prefix + it } }.toSet()
        val unread = definedKeys.filterNot { key ->
            "\"$key\"" in code ||
                (key.endsWith(".plural") && "\"${key.removeSuffix(".plural")}\"" in code) ||
                key in builtKeys
        }.sorted()
        assertTrue("Keys no code reads; delete them:\n" + unread.joinToString("\n"), unread.isEmpty())
    }

    private fun String.plural() = "$this.plural"

    private val mainSourceRoots = listOf(
        "shared/src/commonMain/kotlin",
        "shared/src/androidMain/kotlin",
        "shared/src/iosMain/kotlin",
        "androidApp/src/main/kotlin",
    )

    private fun sources(): List<Pair<File, String>> =
        mainSourceRoots.map(::repoFile).flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" } }
            .map { it to it.readText() }
            .toList()

    private fun lineOf(text: String, match: MatchResult) = text.substring(0, match.range.first).count { it == '\n' } + 1

    @Test
    fun `every literal key passed to AppStrings is defined in a string map`() {
        val root = checkNotNull(repoFile("settings.gradle.kts").absoluteFile.parentFile)
        val sources = sources().map { it.first }
        assertTrue("No Kotlin sources found under $mainSourceRoots", sources.isNotEmpty())

        var checked = 0
        val missing = sources.flatMap { file ->
            val text = file.readText()
            literalKeyCall.findAll(text)
                .filterNot { '$' in it.groupValues[1] }
                .onEach { checked++ }
                .filterNot { it.groupValues[1] in definedKeys }
                .map { match ->
                    val line = text.substring(0, match.range.first).count { it == '\n' } + 1
                    "${match.groupValues[1]} at ${file.relativeTo(root)}:$line"
                }
                .toList()
        }

        assertTrue("Scan found no literal AppStrings keys; the pattern is probably broken", checked > 0)
        assertTrue(
            "AppStrings keys used in code but defined in no string map:\n" + missing.joinToString("\n"),
            missing.isEmpty()
        )
    }
}
