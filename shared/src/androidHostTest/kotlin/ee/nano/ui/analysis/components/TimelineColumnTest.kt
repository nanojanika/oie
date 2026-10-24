package ee.nano.ui.analysis.components

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.MedicationCohort
import ee.nano.ui.analysis.SelectedComparisonEvidence
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineColumnTest {

    @Test
    fun `accessibility label follows the selected language`() {
        val day = day(
            dominantPollen = PollenIndicator.BIRCH,
            pollenSeverity = PollenSeverity.HIGH,
            hasSymptoms = true,
            isMedicationDay = true
        )

        assertEquals(
            "10 August 2026: Pollen: Birch (High), Symptoms recorded, Medication day",
            timelineAccessibilityLabel(day, AppLanguage.EN)
        )
        assertEquals(
            "10. august 2026: Õietolm: Kask (Kõrge), Sümptomid märgitud, Ravimipäev",
            timelineAccessibilityLabel(day, AppLanguage.ET)
        )
    }

    @Test
    fun `a running course's day without a scheduled dose is not spoken as a medication day`() {
        val offDay = day(dominantPollen = null, pollenSeverity = PollenSeverity.NONE).copy(isMedicationCourseActive = true)

        assertEquals(
            "10 August 2026: Pollen: None (Not detected), No symptoms recorded, Medication course running, no dose this day",
            timelineAccessibilityLabel(offDay, AppLanguage.EN)
        )
        assertEquals(
            "10. august 2026: Õietolm: Ei ole (Ei tuvastatud), Sümptomeid pole, Ravimikuur käib, sel päeval annust pole",
            timelineAccessibilityLabel(offDay, AppLanguage.ET)
        )
    }

    @Test
    fun `a date the formatter cannot read is spoken as it is`() {
        val day = day(dominantPollen = null, pollenSeverity = PollenSeverity.NONE).copy(date = "bad")

        assertEquals(
            "bad: Pollen: None (Not detected), No symptoms recorded, Day without medication",
            timelineAccessibilityLabel(day, AppLanguage.EN)
        )
    }

    @Test
    fun `accessibility label distinguishes unknown pollen from no pollen`() {
        val unknownPollen = day(
            dominantPollen = null,
            pollenSeverity = PollenSeverity.HIGH
        )
        val noPollen = day(
            dominantPollen = null,
            pollenSeverity = PollenSeverity.NONE
        )

        assertEquals(
            "10 August 2026: Pollen: Unknown type (High), No symptoms recorded, Day without medication",
            timelineAccessibilityLabel(unknownPollen, AppLanguage.EN)
        )
        assertEquals(
            "10 August 2026: Pollen: None (Not detected), No symptoms recorded, Day without medication",
            timelineAccessibilityLabel(noPollen, AppLanguage.EN)
        )
    }

    @Test
    fun `accessibility label announces selected non-dominant pollen contribution`() {
        val selectedEvidence = SelectedComparisonEvidence(
            indicator = PollenIndicator.GRASS,
            cohort = MedicationCohort.NON_MEDICATION,
            exposedDates = setOf("2026-08-10"),
            overlapDates = setOf("2026-08-10")
        )

        assertEquals(
            "10 August 2026: Pollen: Birch (High), Symptoms recorded, Day without medication. Grasses, Without medication, symptom overlap, exposure without symptoms",
            timelineAccessibilityLabel(
                day(dominantPollen = PollenIndicator.BIRCH, pollenSeverity = PollenSeverity.HIGH, hasSymptoms = true),
                AppLanguage.EN,
                selectedEvidence
            )
        )
    }

    @Test
    fun `accessibility label distinguishes exposure only and ignores non-contributing dates`() {
        val selectedEvidence = SelectedComparisonEvidence(
            indicator = PollenIndicator.GRASS,
            cohort = MedicationCohort.NON_MEDICATION,
            exposedDates = setOf("2026-08-10"),
            overlapDates = emptySet()
        )
        val contributingDay = day(
            dominantPollen = PollenIndicator.BIRCH,
            pollenSeverity = PollenSeverity.HIGH,
            hasSymptoms = false
        )

        assertEquals(
            "10 August 2026: Pollen: Birch (High), No symptoms recorded, Day without medication. Grasses, Without medication, exposure without symptoms",
            timelineAccessibilityLabel(contributingDay, AppLanguage.EN, selectedEvidence)
        )
        assertEquals(
            "10 August 2026: Pollen: Birch (High), No symptoms recorded, Day without medication",
            timelineAccessibilityLabel(
                contributingDay,
                AppLanguage.EN,
                selectedEvidence.copy(exposedDates = setOf("2026-08-11"))
            )
        )
    }

    @Test
    fun `an unknown day announces that its pollen could not be loaded`() {
        val unknown = day(dominantPollen = null, pollenSeverity = PollenSeverity.NONE, isPollenUnknown = true)

        assertEquals(
            "10 August 2026: Pollen: could not be loaded (Unknown), No symptoms recorded, Day without medication",
            timelineAccessibilityLabel(unknown, AppLanguage.EN)
        )
        assertEquals(
            "10. august 2026: Õietolm: andmeid ei õnnestunud laadida (Teadmata), Sümptomeid pole, Ravimita päev",
            timelineAccessibilityLabel(unknown, AppLanguage.ET)
        )
        assertEquals("Unknown", timelineSeverityLabel(unknown, AppLanguage.EN))
        assertEquals("Teadmata", timelineSeverityLabel(unknown, AppLanguage.ET))
        assertEquals(
            "a known no-pollen day keeps its level caption",
            PollenSeverity.NONE.label(AppLanguage.EN),
            timelineSeverityLabel(unknown.copy(isPollenUnknown = false), AppLanguage.EN)
        )
    }

    @Test
    fun `the day sheet says an unknown day's pollen could not be loaded`() {
        val unknown = day(dominantPollen = null, pollenSeverity = PollenSeverity.NONE, isPollenUnknown = true)

        assertEquals("unknown (data could not be loaded)", dailySummaryPollenValue(unknown, AppLanguage.EN))
        assertEquals("teadmata (andmeid ei õnnestunud laadida)", dailySummaryPollenValue(unknown, AppLanguage.ET))
        assertEquals("None", dailySummaryPollenValue(unknown.copy(isPollenUnknown = false), AppLanguage.EN))
    }

    private fun day(
        dominantPollen: PollenIndicator?,
        pollenSeverity: PollenSeverity,
        hasSymptoms: Boolean = false,
        isMedicationDay: Boolean = false,
        isPollenUnknown: Boolean = false,
    ) = DailyEffectiveness(
        date = "2026-08-10",
        dominantPollen = dominantPollen,
        pollenSeverity = pollenSeverity,
        hasSymptoms = hasSymptoms,
        symptoms = emptyList(),
        isMedicationDay = isMedicationDay,
        medications = emptyList(),
        isPollenUnknown = isPollenUnknown
    )
}
