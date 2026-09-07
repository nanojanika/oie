package ee.nano.util

import ee.nano.util.strings.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStringsModularParityTest {

    @Test
    fun `modular string maps contain all 647 unique keys`() {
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

        val combinedKeys = allMaps.flatMap { it.keys }.toSet()
        
        assertEquals("Total unique key count mismatch", 647, combinedKeys.size)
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
        assertEquals(15, SymptomNameTranslations.size)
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
