package ee.nano.util

import ee.nano.util.strings.*
import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStringsModularParityTest {

    @Test
    fun `every key has Estonian and English text`() {
        val allMaps = listOf(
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
        )
        val entries = allMaps.flatMap { it.entries }
        assertTrue("No string entries found", entries.size > 100)

        val incomplete = entries.flatMap { (key, byLang) ->
            AppLanguage.entries.filter { byLang[it].isNullOrBlank() }.map { "$key: no ${it.name}" }
        }
        assertTrue("Keys missing a language:\n" + incomplete.joinToString("\n"), incomplete.isEmpty())
    }

    private val allEntries: Map<String, Map<AppLanguage, String>> = listOf(
        NavStrings, ForecastStrings, PollenStrings, DiaryStrings, MedicationStrings,
        AnalysisStrings, SettingsStrings, CommonStrings, NotificationStrings, EffectivenessStrings, OverlapFilterStrings
    ).fold(emptyMap()) { all, map -> all + map }

    private fun placeholders(text: String): Set<String> =
        Regex("""\{\w+}|%(?:\d+\$)?[sd]""").findAll(text).map { it.value }.toSet()

    @Test
    fun `every plural form has its base form in both languages with the same placeholders`() {
        val plurals = allEntries.keys.filter { it.endsWith(".plural") }
        assertTrue("No plural forms found", plurals.size >= 5)
        val problems = plurals.flatMap { pluralKey ->
            val baseKey = pluralKey.removeSuffix(".plural")
            val base = allEntries[baseKey] ?: return@flatMap listOf("$pluralKey: no base key $baseKey")
            val plural = allEntries.getValue(pluralKey)
            AppLanguage.entries.mapNotNull { lang ->
                val one = base[lang]
                val other = plural[lang]
                when {
                    one.isNullOrBlank() || other.isNullOrBlank() -> "$pluralKey: no ${lang.name} in one of the forms"
                    placeholders(one) != placeholders(other) -> "$pluralKey: ${lang.name} placeholders differ from $baseKey"
                    else -> null
                }
            }
        }
        assertTrue("Plural problems:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun `a key with a plural form is only read through getPlural`() {
        val bases = allEntries.keys.filter { it.endsWith(".plural") }.map { it.removeSuffix(".plural") }.toSet()
        val plainGet = Regex("""AppStrings\.get\(\s*"([^"]+)"""")
        val offenders = listOf(
            "shared/src/commonMain/kotlin",
            "shared/src/androidMain/kotlin",
            "shared/src/iosMain/kotlin",
            "androidApp/src/main/kotlin",
        ).map(::repoFile).asSequence()
            .flatMap { root -> root.walkTopDown() }
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                plainGet.findAll(kotlinWithoutComments(file.readText()))
                    .filter { it.groupValues[1] in bases }
                    .map { "${file.name}: ${it.groupValues[1]}" }
            }.toList()
        assertTrue("Read these through AppStrings.getPlural:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `strings xml holds only the launcher name`() {
        listOf("values", "values-en").forEach { dir ->
            val xml = repoFile("androidApp/src/main/res/$dir/strings.xml").readText()
            val names = Regex("""<string\s+name="([^"]+)"""").findAll(xml).map { it.groupValues[1] }.toList()
            assertEquals("$dir/strings.xml", listOf("app_name"), names)
        }
    }

    @Test
    fun `no duplicate keys exist across modules`() {
        val allMaps = listOf(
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
        )

        val keysByModule = allMaps.flatMap { it.keys }
        val duplicates = keysByModule.groupBy { it }.filter { it.value.size > 1 }.keys
        
        assertTrue("Duplicate keys found across modules: $duplicates", duplicates.isEmpty())
    }

    @Test
    fun `SymptomNameTranslations contains all expected mappings`() {
        assertEquals(16, SymptomNameTranslations.size)
        assertEquals("Unknown symptom", SymptomNameTranslations["Tundmatu sümptom"])
        assertEquals("Sneezing", SymptomNameTranslations["Aevastamine"])
        assertEquals("Fever", SymptomNameTranslations["Palavik"])
    }

    @Test
    fun `MedicationNameCorrections contains all expected corrections`() {
        assertEquals(3, MedicationNameCorrections.size)
        assertEquals("Loratadiin (Claritin)", MedicationNameCorrections["Loratadiiin (Claritin)"])
    }

    @Test
    fun `MedicationNameTranslations contains all expected mappings`() {
        assertEquals(8, MedicationNameTranslations.size)
        assertEquals("Cetirizine (Zyrtec)", MedicationNameTranslations["Tsetirisiin (Zyrtec)"])
    }
}
