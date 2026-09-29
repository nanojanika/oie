package ee.nano.util

import ee.nano.util.strings.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStringsModularParityTest {

    @Test
    fun `every key has Estonian and English text`() {
        val allMaps = listOf(
            NavStrings,
            ForecastStrings,
            OieStrings,
            DiaryStrings,
            MedicationStrings,
            AnalysisStrings,
            SettingsStrings,
            CommonStrings,
            NotificationStrings,
            EffectivenessStrings
        )
        val entries = allMaps.flatMap { it.entries }
        assertTrue("No string entries found", entries.size > 100)

        val incomplete = entries.flatMap { (key, byLang) ->
            AppLanguage.entries.filter { byLang[it].isNullOrBlank() }.map { "$key: no ${it.name}" }
        }
        assertTrue("Keys missing a language:\n" + incomplete.joinToString("\n"), incomplete.isEmpty())
    }

    @Test
    fun `no duplicate keys exist across modules`() {
        val allMaps = listOf(
            NavStrings, 
            ForecastStrings, 
            OieStrings, 
            DiaryStrings, 
            MedicationStrings, 
            AnalysisStrings, 
            SettingsStrings, 
            CommonStrings, 
            NotificationStrings, 
            EffectivenessStrings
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
