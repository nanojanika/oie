package ee.nano.ui.analysis.components

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MedicationComparisonNoteTest {

    @Test
    fun `a failed selected city is named in both languages`() {
        val analysis = analysis(selected = PollenStation.TARTU, failed = setOf(PollenStation.TARTU, PollenStation.TALLINN))

        assertEquals(
            "Could not load pollen data for Tartu. Days without records are unknown on the timeline and left out of the comparison.",
            unavailableSelectedCityNote(analysis, AppLanguage.EN)
        )
        assertEquals(
            "Õietolmuandmeid ei õnnestunud laadida: Tartu. Kirjeteta päevad on ajajoonel teadmata ja jäävad võrdlusest välja.",
            unavailableSelectedCityNote(analysis, AppLanguage.ET)
        )
    }

    @Test
    fun `no note when only a record city failed`() {
        val analysis = analysis(selected = PollenStation.TARTU, failed = setOf(PollenStation.TALLINN))

        assertNull(unavailableSelectedCityNote(analysis, AppLanguage.EN))
    }

    @Test
    fun `no note when nothing failed or the selected city is unknown`() {
        assertNull(unavailableSelectedCityNote(analysis(selected = PollenStation.TARTU, failed = emptySet()), AppLanguage.EN))
        assertNull(unavailableSelectedCityNote(analysis(selected = null, failed = setOf(PollenStation.TARTU)), AppLanguage.EN))
    }

    private fun analysis(selected: PollenStation?, failed: Set<PollenStation>) =
        EffectivenessAnalysis(emptyList(), emptyList(), unavailableStations = failed, selectedStation = selected)
}
