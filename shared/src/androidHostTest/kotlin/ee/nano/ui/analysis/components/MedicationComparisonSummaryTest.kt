package ee.nano.ui.analysis.components

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.ComparisonEvidence
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.domain.model.MedicationCohort
import ee.nano.domain.model.MedicationCohortStats
import ee.nano.domain.model.PollenComparison
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.analysis.EffectivenessTimelineUiState
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MedicationComparisonSummaryTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun evidence(medNum: Int, medDen: Int, nonNum: Int, nonDen: Int): ComparisonEvidence.Comparable {
        val medRate = if (medDen > 0) medNum.toFloat() / medDen else 0f
        val nonRate = if (nonDen > 0) nonNum.toFloat() / nonDen else 0f
        return ComparisonEvidence.Comparable(
            MedicationCohortStats(MedicationCohort.MEDICATION, medNum, medDen, medRate),
            MedicationCohortStats(MedicationCohort.NON_MEDICATION, nonNum, nonDen, nonRate)
        )
    }

    @Test
    fun `both cohorts exposed show counts, a signed difference and the interpretation in English`() {
        val texts = comparisonSummaryTexts(evidence(1, 4, 2, 4), AppLanguage.EN)

        assertEquals("With medication: 1 of 4 exposed days had recorded symptoms", texts.medicationLine)
        assertEquals("Without medication: 2 of 4 exposed days had recorded symptoms", texts.nonMedicationLine)
        val difference = requireNotNull(texts.difference)
        assertEquals("With medication minus without medication: \u221225 pp", difference.visible)
        assertEquals("With medication minus without medication: negative 25 percentage points", difference.spoken)
        assertEquals(
            "With medication, recorded symptom overlap on pollen-exposure days was 25 percentage points lower; " +
                "this may be worth monitoring.",
            difference.interpretation
        )
    }

    @Test
    fun `the Estonian texts use the same counts and wording`() {
        val texts = comparisonSummaryTexts(evidence(3, 4, 1, 4), AppLanguage.ET)

        assertEquals("Ravimiga: 4 kokkupuutepäevast 3 päeval märgiti sümptomid", texts.medicationLine)
        val difference = requireNotNull(texts.difference)
        assertEquals("Ravimiga miinus ravimita: +50 pp", difference.visible)
        assertEquals("Ravimiga miinus ravimita: positiivne 50 protsendipunkti", difference.spoken)
        assertEquals(
            "Ravimipäevadel oli märgitud sümptomite kattuvus kokkupuutepäevadel 50 protsendipunkti võrra suurem; " +
                "seda võib olla väärt jälgida.",
            difference.interpretation
        )
        assertEquals(
            "Ravimipäevadel ja ravimita päevadel oli märgitud sümptomite kattuvus kokkupuutepäevadel sama.",
            comparisonSummaryTexts(evidence(1, 4, 1, 4), AppLanguage.ET).difference?.interpretation
        )
    }

    @Test
    fun `one exposed day and one point read in the singular in both languages`() {
        val en = comparisonSummaryTexts(evidence(1, 1, 99, 100), AppLanguage.EN)
        assertEquals("With medication: 1 of 1 exposed day had recorded symptoms", en.medicationLine)
        val difference = requireNotNull(en.difference)
        assertEquals("With medication minus without medication: +1 pp", difference.visible)
        assertEquals("With medication minus without medication: positive 1 percentage point", difference.spoken)
        assertEquals(
            "With medication, recorded symptom overlap on pollen-exposure days was 1 percentage point higher; " +
                "this may be worth monitoring.",
            difference.interpretation
        )
        val et = requireNotNull(comparisonSummaryTexts(evidence(1, 1, 99, 100), AppLanguage.ET).difference)
        assertEquals("Ravimiga miinus ravimita: positiivne 1 protsendipunkt", et.spoken)
    }

    @Test
    fun `the difference is the two shown whole percentages subtracted`() {
        assertEquals("+3 pp", visiblePoints(evidence(21, 40, 20, 40)))
        assertEquals("\u221212 pp", visiblePoints(evidence(1, 8, 1, 4)))
        assertEquals("+20 pp", visiblePoints(evidence(1, 3, 1, 8)))
        val tie = requireNotNull(comparisonSummaryTexts(evidence(1, 3, 33, 100), AppLanguage.EN).difference)
        assertEquals("With medication minus without medication: 0 pp", tie.visible)
        assertEquals("With medication minus without medication: zero percentage points", tie.spoken)
        assertEquals(
            "With and without medication, recorded symptom overlap on pollen-exposure days was the same.",
            tie.interpretation
        )
        assertEquals("0 pp", visiblePoints(evidence(2, 6, 1, 3)))
    }

    private fun visiblePoints(evidence: ComparisonEvidence): String? =
        comparisonSummaryTexts(evidence, AppLanguage.EN).difference?.visible?.substringAfter(": ")

    @Test
    fun `a cohort whose exposed days had no symptoms says none`() {
        assertEquals(
            "With medication: none of 4 exposed days had recorded symptoms",
            comparisonSummaryTexts(evidence(0, 4, 2, 4), AppLanguage.EN).medicationLine
        )
        assertEquals(
            "Ravimiga: 4 kokkupuutepäevast ühelgi päeval ei märgitud sümptomeid",
            comparisonSummaryTexts(evidence(0, 4, 2, 4), AppLanguage.ET).medicationLine
        )
        assertEquals(
            "Without medication: the 1 exposed day had no recorded symptoms",
            comparisonSummaryTexts(evidence(2, 4, 0, 1), AppLanguage.EN).nonMedicationLine
        )
    }

    @Test
    fun `an unexposed cohort shows no difference or interpretation`() {
        val texts = comparisonSummaryTexts(evidence(2, 3, 0, 0), AppLanguage.EN)

        assertEquals("With medication: 2 of 3 exposed days had recorded symptoms", texts.medicationLine)
        assertEquals("Without medication: no measured exposure days", texts.nonMedicationLine)
        assertNull(texts.difference)
        assertEquals(
            "Ravimita: mõõdetud kokkupuutepäevi pole",
            comparisonSummaryTexts(evidence(2, 3, 0, 0), AppLanguage.ET).nonMedicationLine
        )
    }

    @Test
    fun `no text claims the medication has an effect`() {
        val claims = Regex(
            """(effect|efficac|work|help|reduc|improv|relie|prevent|treat|tõhus|mõju|toim|aitab|aita|vähend|paran|leevend|ravib)""",
            RegexOption.IGNORE_CASE
        )
        val cases = listOf(
            evidence(1, 4, 3, 4), evidence(3, 4, 1, 4), evidence(1, 4, 1, 4), evidence(1, 1, 99, 100),
            evidence(0, 4, 2, 4), evidence(1, 4, 0, 0)
        )
        cases.forEach { ev ->
            AppLanguage.entries.forEach { lang ->
                val texts = comparisonSummaryTexts(ev, lang)
                listOfNotNull(
                    texts.medicationLine,
                    texts.nonMedicationLine,
                    texts.difference?.visible,
                    texts.difference?.spoken,
                    texts.difference?.interpretation
                ).forEach { assertFalse(it, claims.containsMatchIn(it)) }
            }
        }
    }

    private fun setCard(evidence: ComparisonEvidence) {
        val analysis = EffectivenessAnalysis(
            timeline = listOf(
                DailyEffectiveness(
                    date = "2026-06-01",
                    dominantPollen = PollenIndicator.BIRCH,
                    pollenSeverity = PollenSeverity.LOW,
                    hasSymptoms = false,
                    symptoms = emptyList(),
                    isMedicationDay = false,
                    medications = emptyList()
                )
            ),
            pollenComparisons = listOf(PollenComparison(PollenIndicator.BIRCH, evidence))
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    MedicationComparisonOverview(uiState = EffectivenessTimelineUiState.Success(analysis), onRetry = {})
                }
            }
        }
    }

    @Test
    fun `the card renders the summary with the spoken difference and the headers' percentages`() {
        setCard(evidence(1, 8, 1, 4))

        composeRule.onNodeWithTag("$COMPARISON_SUMMARY_TAG-BIRCH").assertExists()
        composeRule.onNodeWithText("With medication: 1 of 8 exposed days had recorded symptoms").assertExists()
        composeRule.onNodeWithText("(8, 13%)").assertExists()
        composeRule.onNodeWithText("(4, 25%)").assertExists()
        composeRule.onNode(hasContentDescription("With medication minus without medication: negative 12 percentage points"))
            .assertExists()
        composeRule.onNodeWithText("this may be worth monitoring.", substring = true).assertExists()
        composeRule.onNodeWithText("Recorded overlap does not prove causation", substring = true).assertExists()
    }

    @Test
    fun `the card leaves out the difference and interpretation when a cohort is unexposed`() {
        setCard(evidence(2, 3, 0, 0))

        composeRule.onNodeWithText("Without medication: no measured exposure days").assertExists()
        composeRule.onNodeWithText("minus without medication", substring = true).assertDoesNotExist()
        composeRule.onNode(hasContentDescription("minus without medication", substring = true)).assertDoesNotExist()
        composeRule.onNodeWithText("worth monitoring", substring = true).assertDoesNotExist()
    }
}
