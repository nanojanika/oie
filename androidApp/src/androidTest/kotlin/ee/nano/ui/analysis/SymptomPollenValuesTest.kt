package ee.nano.ui.analysis

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import ee.nano.domain.analysis.PollenValueSummary
import ee.nano.domain.analysis.SymptomPollenSummary
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.SymptomRecord
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SymptomPollenValuesTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun showsMarkedDayAndEveryAllergySymptomWithLocalizedPositiveValues() {
        val sneezing = SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧")
        val cough = SymptomRecord(id = 2, nameEt = "Köha", icon = "😷")

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    Box(Modifier.width(320.dp)) {
                        SymptomPollenValueSections(
                            markedDayPollenValues = listOf(
                                PollenValueSummary(PollenIndicator.GRASS, 15f, totalCount = 1, medicatedCount = 0, nonMedicatedCount = 1)
                            ),
                            markedDayTotalCount = 1,
                            markedDayMedicatedCount = 0,
                            markedDayNonMedicatedCount = 1,
                            allergySymptomPollenValues = listOf(
                                SymptomPollenSummary(cough, emptyList(), totalCount = 2, medicatedCount = 1, nonMedicatedCount = 1),
                                SymptomPollenSummary(
                                    sneezing,
                                    listOf(PollenValueSummary(PollenIndicator.BIRCH, 12.5f, totalCount = 1, medicatedCount = 0, nonMedicatedCount = 1)),
                                    totalCount = 1,
                                    medicatedCount = 0,
                                    nonMedicatedCount = 1
                                )
                            )
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Päevamärge õietolmu päevadel").assertIsDisplayed()

        val markedDayHeaderDesc = "Päevamärge, 1 kord: 0 ravimiga, 1 ravimita"
        composeRule.onNodeWithContentDescription(markedDayHeaderDesc, substring = true).assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Aevastamine, 1 kord:", substring = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Köha, 2 korda", substring = true).assertIsDisplayed()

        val markedDayPollenDesc =
            pollenValueAccessibilityText(
                "Päevamärge",
                PollenValueSummary(PollenIndicator.GRASS, 15f, totalCount = 1, medicatedCount = 0, nonMedicatedCount = 1),
                AppLanguage.ET,
                withLevel = true
            )
        composeRule.onNodeWithContentDescription(markedDayPollenDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            "Aevastamine, 1 kord: 0 ravimiga, 1 ravimita"
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            "Köha, 2 korda: 1 ravimiga, 1 ravimita"
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            "Köha: Mõõdetud õietolmuväärtusi (vähemalt 1) pole"
        ).assertIsDisplayed()

        val markedDayTop = composeRule.onNodeWithTag("symptom-pollen-section-markedDay")
            .fetchSemanticsNode().boundsInRoot.top
        val sneezingTop = composeRule.onNodeWithTag("symptom-pollen-section-symptom-1")
            .fetchSemanticsNode().boundsInRoot.top
        val coughTop = composeRule.onNodeWithTag("symptom-pollen-section-symptom-2")
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(markedDayTop < coughTop)
        assertTrue(coughTop < sneezingTop)
    }

    @Test
    fun narrowLargeTextLayoutWrapsEveryPollenValueInsideTheSection() {
        val longSymptom = SymptomRecord(
            id = 7,
            nameEt = "Very long custom allergy symptom name that must wrap",
            icon = "🫢",
            isCustom = true
        )
        val values = PollenIndicator.entries.mapIndexed { index, indicator ->
            PollenValueSummary(indicator, index + 1.5f, totalCount = 1, medicatedCount = 1, nonMedicatedCount = 0)
        }

        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.EN,
                LocalDensity provides Density(density.density, fontScale = 2f)
            ) {
                MaterialTheme {
                    LazyColumn(
                        modifier = Modifier
                            .width(280.dp)
                            .height(500.dp)
                    ) {
                        item {
                            SymptomPollenValueSections(
                                markedDayPollenValues = emptyList(),
                                markedDayTotalCount = 0,
                                markedDayMedicatedCount = 0,
                                markedDayNonMedicatedCount = 0,
                                allergySymptomPollenValues = listOf(
                                    SymptomPollenSummary(longSymptom, values, totalCount = 1, medicatedCount = 1, nonMedicatedCount = 0)
                                )
                            )
                        }
                    }
                }
            }
        }

        val section = composeRule.onNodeWithTag("symptom-pollen-section-symptom-7")
        val sectionBounds = section.fetchSemanticsNode().boundsInRoot
        values.forEach { pollenValue ->
            val description = pollenValueAccessibilityText(
                longSymptom.nameEt,
                pollenValue,
                AppLanguage.EN,
                withLevel = true
            )
            val item = composeRule.onNodeWithContentDescription(description)
            item.performScrollTo().assertIsDisplayed()
            val itemBounds = item.fetchSemanticsNode().boundsInRoot
            assertTrue("${pollenValue.indicator} starts outside its section", itemBounds.left >= sectionBounds.left)
            assertTrue("${pollenValue.indicator} ends outside its section", itemBounds.right <= sectionBounds.right)
        }
    }

    @Test
    fun expandedLayoutPlacesMultiplePollenValuesOnTheSameRow() {
        val symptom = SymptomRecord(id = 9, nameEt = "Aevastamine", icon = "🤧")
        val birch = PollenValueSummary(PollenIndicator.BIRCH, 12f, totalCount = 1, medicatedCount = 0, nonMedicatedCount = 1)
        val grass = PollenValueSummary(PollenIndicator.GRASS, 18f, totalCount = 1, medicatedCount = 1, nonMedicatedCount = 0)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    Box(Modifier.width(600.dp)) {
                        SymptomPollenValueSections(
                            markedDayPollenValues = emptyList(),
                            markedDayTotalCount = 0,
                            markedDayMedicatedCount = 0,
                            markedDayNonMedicatedCount = 0,
                            allergySymptomPollenValues = listOf(
                                SymptomPollenSummary(symptom, listOf(birch, grass), totalCount = 1, medicatedCount = 1, nonMedicatedCount = 0)
                            )
                        )
                    }
                }
            }
        }

        val birchDescription = pollenValueAccessibilityText("Sneezing", birch, AppLanguage.EN, withLevel = true)
        val grassDescription = pollenValueAccessibilityText("Sneezing", grass, AppLanguage.EN, withLevel = true)

        val birchBounds = composeRule.onNodeWithContentDescription(birchDescription).fetchSemanticsNode().boundsInRoot
        val grassBounds = composeRule.onNodeWithContentDescription(grassDescription).fetchSemanticsNode().boundsInRoot

        assertTrue(birchBounds.top == grassBounds.top)
        assertTrue(birchBounds.right <= grassBounds.left)
    }
}
