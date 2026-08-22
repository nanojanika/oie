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
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import ee.nano.domain.analysis.OieValueSummary
import ee.nano.domain.analysis.SymptomOieSummary
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.SymptomRecord
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SymptomOieValuesTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun showsWellbeingAndEveryAllergySymptomWithLocalizedPositiveValues() {
        val sneezing = SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧")
        val cough = SymptomRecord(id = 2, nameEt = "Köha", icon = "😷")

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ET) {
                MaterialTheme {
                    Box(Modifier.width(320.dp)) {
                        SymptomOieValueSections(
                            wellbeingOieValues = listOf(
                                OieValueSummary(OieIndicator.GRASS, 15f, totalCount = 1, medicatedCount = 0, nonMedicatedCount = 1)
                            ),
                            wellbeingTotalCount = 1,
                            wellbeingMedicatedCount = 0,
                            wellbeingNonMedicatedCount = 1,
                            allergySymptomOieValues = listOf(
                                SymptomOieSummary(cough, emptyList(), totalCount = 2, medicatedCount = 1, nonMedicatedCount = 1),
                                SymptomOieSummary(
                                    sneezing,
                                    listOf(OieValueSummary(OieIndicator.BIRCH, 12.5f, totalCount = 1, medicatedCount = 0, nonMedicatedCount = 1)),
                                    totalCount = 1, medicatedCount = 0, nonMedicatedCount = 1
                                )
                            )
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Enesetunne õietolmu päevadel").assertIsDisplayed()
        composeRule.onNodeWithText("Enesetunne").assertIsDisplayed()
        composeRule.onNodeWithText("Aevastamine").assertIsDisplayed()
        composeRule.onNodeWithText("Köha").assertIsDisplayed()
        
        composeRule.onNodeWithText("1").assertIsDisplayed()
        composeRule.onNodeWithText("2").assertIsDisplayed()

        composeRule.onNodeWithContentDescription(
            "Enesetunne: Kõrrelised, keskmine mõõdetud väärtus 15 tk/m³ (1 korda: 0 ravimiga, 1 ravimita)"
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            "Aevastamine, 1 korda: 0 ravimiga, 1 ravimita"
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            "Köha, 2 korda: 1 ravimiga, 1 ravimita"
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            "Köha: Positiivseid mõõdetud õietolmuväärtusi pole"
        ).assertIsDisplayed()

        val wellbeingTop = composeRule.onNodeWithTag("symptom-oie-section-wellbeing")
            .fetchSemanticsNode().boundsInRoot.top
        val sneezingTop = composeRule.onNodeWithTag("symptom-oie-section-symptom-1")
            .fetchSemanticsNode().boundsInRoot.top
        val coughTop = composeRule.onNodeWithTag("symptom-oie-section-symptom-2")
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(wellbeingTop < sneezingTop)
        assertTrue(sneezingTop < coughTop)
    }

    @Test
    fun narrowLargeTextLayoutWrapsEveryOieValueInsideTheSection() {
        val longSymptom = SymptomRecord(
            id = 7,
            nameEt = "Very long custom allergy symptom name that must wrap",
            icon = "🫢",
            isCustom = true
        )
        val values = OieIndicator.entries.mapIndexed { index, indicator ->
            OieValueSummary(indicator, index + 1.5f, totalCount = 1, medicatedCount = 1, nonMedicatedCount = 0)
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
                            SymptomOieValueSections(
                                wellbeingOieValues = emptyList(),
                                wellbeingTotalCount = 0,
                                wellbeingMedicatedCount = 0,
                                wellbeingNonMedicatedCount = 0,
                                allergySymptomOieValues = listOf(
                                    SymptomOieSummary(longSymptom, values, totalCount = 1, medicatedCount = 1, nonMedicatedCount = 0)
                                )
                            )
                        }
                    }
                }
            }
        }

        val section = composeRule.onNodeWithTag("symptom-oie-section-symptom-7")
        val sectionBounds = section.fetchSemanticsNode().boundsInRoot
        values.forEach { oieValue ->
            val description = oieValueAccessibilityText(
                longSymptom.nameEt,
                oieValue,
                AppLanguage.EN
            )
            val item = composeRule.onNodeWithContentDescription(description)
            item.performScrollTo().assertIsDisplayed()
            val itemBounds = item.fetchSemanticsNode().boundsInRoot
            assertTrue("${oieValue.indicator} starts outside its section", itemBounds.left >= sectionBounds.left)
            assertTrue("${oieValue.indicator} ends outside its section", itemBounds.right <= sectionBounds.right)
        }
        composeRule.onNodeWithContentDescription(
            "Very long custom allergy symptom name that must wrap: Alternaria, " +
                "average measured value 1.5 grains/m³"
        ).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun expandedLayoutPlacesMultipleOieValuesOnTheSameRow() {
        val symptom = SymptomRecord(id = 9, nameEt = "Aevastamine", icon = "🤧")
        val birch = OieValueSummary(OieIndicator.BIRCH, 12f, totalCount = 1, medicatedCount = 0, nonMedicatedCount = 1)
        val grass = OieValueSummary(OieIndicator.GRASS, 18f, totalCount = 1, medicatedCount = 1, nonMedicatedCount = 0)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.EN) {
                MaterialTheme {
                    Box(Modifier.width(600.dp)) {
                        SymptomOieValueSections(
                            wellbeingOieValues = emptyList(),
                            wellbeingTotalCount = 0,
                            wellbeingMedicatedCount = 0,
                            wellbeingNonMedicatedCount = 0,
                            allergySymptomOieValues = listOf(
                                SymptomOieSummary(symptom, listOf(birch, grass), totalCount = 1, medicatedCount = 1, nonMedicatedCount = 0)
                            )
                        )
                    }
                }
            }
        }

        val birchDescription = oieValueAccessibilityText("Sneezing", birch, AppLanguage.EN)
        val grassDescription = oieValueAccessibilityText("Sneezing", grass, AppLanguage.EN)

        val birchBounds = composeRule.onNodeWithContentDescription(birchDescription).fetchSemanticsNode().boundsInRoot
        val grassBounds = composeRule.onNodeWithContentDescription(grassDescription).fetchSemanticsNode().boundsInRoot

        assertTrue(birchBounds.top == grassBounds.top)
        assertTrue(birchBounds.right <= grassBounds.left)
    }
}
