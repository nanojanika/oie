package ee.nano.ui.analysis

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ee.nano.domain.analysis.PollenValueSummary
import ee.nano.domain.analysis.SymptomPollenSummary
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.ui.theme.levelMark
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.theme.subtleDivider
import ee.nano.ui.theme.color
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import java.text.NumberFormat
import java.text.Collator
import java.util.Locale
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.labelExtraSmall
import ee.nano.ui.theme.Spacing
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import ee.nano.domain.model.SymptomRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SymptomPollenValuesLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sectionsMatchThePreSpeedUpLayoutAndTalkBackText() {
        val case = mutableIntStateOf(0)
        val version = mutableIntStateOf(OLD)
        composeRule.setContent {
            val (width, fontScale, lang, symptomCount) = CASES[case.intValue]
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalAppLanguage provides lang,
                LocalDensity provides Density(density.density, fontScale)
            ) {
                MaterialTheme {
                    Box(Modifier.requiredWidth(width).verticalScroll(rememberScrollState())) {
                        val summaries = SUMMARIES.take(symptomCount)
                        if (version.intValue == OLD) {
                            PreSpeedUpSymptomPollenValueSections(MARKED_DAY_VALUES, 30, 10, 20, summaries)
                        } else {
                            SymptomPollenValueSections(MARKED_DAY_VALUES, 30, 10, 20, summaries)
                        }
                    }
                }
            }
        }
        CASES.indices.forEach { index ->
            composeRule.runOnIdle {
                case.intValue = index
                version.intValue = OLD
            }
            val old = snapshot()
            composeRule.runOnIdle { version.intValue = NEW }
            val new = snapshot()
            assertTrue("case ${CASES[index]} rendered nothing", old.size > 20)
            val firstDifference = old.indices.firstOrNull { it > 0 && (it >= new.size || old[it] != new[it]) } ?: old.size
            assertEquals(
                "case ${CASES[index]}: first difference at node $firstDifference, " +
                    "before the speed-up ${old.getOrNull(firstDifference)}, now ${new.getOrNull(firstDifference)}",
                old,
                new
            )
        }
    }

    @Test
    fun sectionsStackFromTheWidthTheFlowRowPairedThem() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ET,
                LocalDensity provides Density(density.density, 1f)
            ) {
                MaterialTheme {
                    Box(Modifier.requiredWidth(WIDE).verticalScroll(rememberScrollState())) {
                        SymptomPollenValueSections(MARKED_DAY_VALUES, 30, 10, 20, SUMMARIES.take(2))
                    }
                }
            }
        }
        val markedDay = composeRule.onNodeWithTag("symptom-pollen-section-markedDay").fetchSemanticsNode().boundsInRoot
        val first = composeRule.onNodeWithTag("symptom-pollen-section-symptom-1").fetchSemanticsNode().boundsInRoot
        val second = composeRule.onNodeWithTag("symptom-pollen-section-symptom-2").fetchSemanticsNode().boundsInRoot
        listOf(first, second).forEach {
            assertEquals(markedDay.left, it.left)
            assertEquals(markedDay.right, it.right)
        }
        assertTrue("one card per line", second.top >= first.bottom)
    }

    private fun snapshot(): List<String> {
        val out = mutableListOf<String>()
        fun visit(node: SemanticsNode) {
            val config = node.config
            val bounds: Rect = node.boundsInRoot
            out += listOf(
                config.getOrNull(SemanticsProperties.TestTag),
                config.getOrNull(SemanticsProperties.ContentDescription),
                config.getOrNull(SemanticsProperties.Text)?.joinToString("|"),
                config.getOrNull(SemanticsProperties.Role),
                config.getOrNull(SemanticsProperties.Heading),
                config.getOrNull(SemanticsProperties.IsTraversalGroup),
                config.getOrNull(SemanticsProperties.StateDescription),
                config.isMergingSemanticsOfDescendants,
                config.map { it.key.name }.sorted(),
                "%.1f,%.1f,%.1f,%.1f".format(Locale.ROOT, bounds.left, bounds.top, bounds.right, bounds.bottom)
            ).joinToString(" / ")
            node.children.forEach(::visit)
        }
        visit(composeRule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        return out
    }

    private data class Case(val width: Dp, val fontScale: Float, val lang: AppLanguage, val symptoms: Int)

    private companion object {
        const val OLD = 0
        const val NEW = 1

        val WIDE = 640.dp
        val CASES = listOf(256.dp, 296.dp, 320.dp, 347.dp, 411.dp, 568.dp).flatMap { width ->
            listOf(1f, 2f).flatMap { scale ->
                listOf(AppLanguage.ET, AppLanguage.EN).flatMap { lang -> listOf(0, 1, 3).map { Case(width, scale, lang, it) } }
            }
        }
        val MARKED_DAY_VALUES = PollenIndicator.entries.mapIndexed { index, indicator ->
            PollenValueSummary(
                indicator,
                3.5f + index * 41.25f,
                totalCount = 30 - index,
                medicatedCount = 10 - index,
                nonMedicatedCount = 20,
                exposedCount = 80
            )
        }
        val SUMMARIES = listOf(
            SymptomPollenSummary(SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧"), MARKED_DAY_VALUES, 45, 20, 25),
            SymptomPollenSummary(SymptomRecord(id = 2, nameEt = "Köha", icon = "😷"), emptyList(), 2, 1, 1),
            SymptomPollenSummary(
                SymptomRecord(id = 3, nameEt = "Very long custom allergy symptom {pollen}", icon = "", isCustom = true),
                MARKED_DAY_VALUES.take(3).map { it.copy(medicatedCount = 0) },
                3,
                0,
                3
            )
        )
    }
}

private val PRE_SPEED_UP_PLACEHOLDER = Regex("\\{(symptom|pollen|value|unit)\\}")
private val PRE_SPEED_UP_MIN_CARD_WIDTH = 300.dp
private val PRE_SPEED_UP_MIN_SUB_CARD_WIDTH = 150.dp

private fun localeFor(lang: AppLanguage): Locale =
    if (lang == AppLanguage.ET) Locale.forLanguageTag("et-EE") else Locale.ENGLISH

private fun preSpeedUpFormat(value: Float, lang: AppLanguage): String {
    return NumberFormat.getNumberInstance(localeFor(lang)).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 1
        isGroupingUsed = false
    }.format(value.toDouble())
}

private fun preSpeedUpAccessibilityText(
    symptomName: String,
    pollenValue: PollenValueSummary,
    lang: AppLanguage
): String {
    val countBreakdown = AppStrings.getPlural("analysis.count_with_breakdown", pollenValue.totalCount, lang)
        .replace("{total}", pollenValue.totalCount.toString())
        .replace("{medicated}", pollenValue.medicatedCount.toString())
        .replace("{nonMedicated}", pollenValue.nonMedicatedCount.toString())

    val exposureInfo = AppStrings.getPlural("analysis.exposure_info", pollenValue.exposedCount, lang)
        .replace("{exposed}", pollenValue.exposedCount.toString())

    val replacements = mapOf(
        "symptom" to symptomName,
        "pollen" to pollenValue.indicator.displayName(lang),
        "value" to preSpeedUpFormat(pollenValue.averageValue, lang),
        "unit" to AppStrings.get("season.unit", lang)
    )
    val base = PRE_SPEED_UP_PLACEHOLDER.replace(
        AppStrings.get("analysis.symptom_pollen.accessibility", lang)
    ) { match -> replacements.getValue(match.groupValues[1]) }

    val level = PollenSeverity.fromMeasured(pollenValue.averageValue, pollenValue.indicator)
    val levelPart = if (level != PollenSeverity.NONE) ", ${level.label(lang)}" else ""
    return "$base$levelPart ($countBreakdown, $exposureInfo)"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreSpeedUpSymptomPollenValueSections(
    markedDayPollenValues: List<PollenValueSummary>,
    markedDayTotalCount: Int,
    markedDayMedicatedCount: Int,
    markedDayNonMedicatedCount: Int,
    allergySymptomPollenValues: List<SymptomPollenSummary>,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val markedDayName = AppStrings.get("pollen.marked_day_default", lang)
    val symptomCollator = remember(lang) { Collator.getInstance(localeFor(lang)) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        Text(
            text = AppStrings.get("analysis.marked_day_impact", lang),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = Spacing.xs)
        )

        Box(
            modifier = Modifier.fillMaxWidth()
        ) {
            PreSpeedUpSymptomPollenValueSection(
                sectionKey = "markedDay",
                icon = MARKED_DAY_ICON,
                symptomName = markedDayName,
                pollenValues = markedDayPollenValues,
                totalCount = markedDayTotalCount,
                medicatedCount = markedDayMedicatedCount,
                nonMedicatedCount = markedDayNonMedicatedCount,
                modifier = Modifier
                    .fillMaxWidth()
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = Spacing.xs),
            color = MaterialTheme.colorScheme.subtleDivider
        )

        Text(
            text = AppStrings.get("analysis.pollen_impact", lang),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = Spacing.xs)
        )

        val localizedSummaries = allergySymptomPollenValues.sortedWith { left, right ->
            val countComparison = right.totalCount.compareTo(left.totalCount)
            if (countComparison != 0) return@sortedWith countComparison

            val leftAverageSum = left.pollenValues.sumOf { it.averageValue.toDouble() }
            val rightAverageSum = right.pollenValues.sumOf { it.averageValue.toDouble() }
            val avgComparison = rightAverageSum.compareTo(leftAverageSum)
            if (avgComparison != 0) return@sortedWith avgComparison

            val nameComparison = symptomCollator.compare(
                AppStrings.translateSymptomName(left.symptom.nameEt, lang),
                AppStrings.translateSymptomName(right.symptom.nameEt, lang)
            )
            if (nameComparison != 0) nameComparison else left.symptom.id.compareTo(right.symptom.id)
        }

        if (localizedSummaries.isEmpty()) {
            Text(
                text = AppStrings.get("analysis.no_symptoms_logged", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.xs)
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                localizedSummaries.forEach { summary ->
                    PreSpeedUpSymptomPollenValueSection(
                        sectionKey = "symptom-${summary.symptom.id}",
                        icon = summary.symptom.icon.ifBlank { "🤧" },
                        symptomName = AppStrings.translateSymptomName(summary.symptom.nameEt, lang),
                        pollenValues = summary.pollenValues,
                        totalCount = summary.totalCount,
                        medicatedCount = summary.medicatedCount,
                        nonMedicatedCount = summary.nonMedicatedCount,
                        modifier = Modifier
                            .widthIn(min = PRE_SPEED_UP_MIN_CARD_WIDTH)
                            .weight(1f)
                    )
                }
            }
        }

        if (showStrongAllergenHint(markedDayPollenValues, allergySymptomPollenValues)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xs)
                    .testTag("strong-allergen-hint"),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = AppStrings.get("analysis.strong_allergen_hint", lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreSpeedUpSymptomPollenValueSection(
    sectionKey: String,
    icon: String,
    symptomName: String,
    pollenValues: List<PollenValueSummary>,
    totalCount: Int,
    medicatedCount: Int,
    nonMedicatedCount: Int,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    Surface(
        modifier = modifier
            .testTag("symptom-pollen-section-$sectionKey"),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    ) {
        Column(
            modifier = Modifier.padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {
                        contentDescription = "$symptomName, " +
                            AppStrings.getPlural("analysis.count_with_breakdown", totalCount, lang)
                                .replace("{total}", totalCount.toString())
                                .replace("{medicated}", medicatedCount.toString())
                                .replace("{nonMedicated}", nonMedicatedCount.toString())
                    }
            ) {
                Text(text = icon, fontSize = EmojiSize.Control)
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = symptomName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = totalCount.toString(),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (medicatedCount > 0) {
                    Spacer(Modifier.width(Spacing.sm))
                    Text(text = "💊", fontSize = EmojiSize.Body)
                    Spacer(Modifier.width(Spacing.xs))
                    Text(
                        text = medicatedCount.toString(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            if (pollenValues.isEmpty()) {
                val emptyText = AppStrings.get("analysis.symptom_pollen.no_positive_values", lang)
                Text(
                    text = emptyText,
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = "$symptomName: $emptyText"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    pollenValues.forEach { pollenValue ->
                        PreSpeedUpPollenValueItem(
                            symptomName = symptomName,
                            pollenValue = pollenValue,
                            modifier = Modifier
                                .widthIn(min = PRE_SPEED_UP_MIN_SUB_CARD_WIDTH)
                                .weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreSpeedUpPollenValueItem(
    symptomName: String,
    pollenValue: PollenValueSummary,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val formattedValue = preSpeedUpFormat(pollenValue.averageValue, lang)
    val unit = AppStrings.get("season.unit", lang)
    Surface(
        modifier = modifier
            .clearAndSetSemantics {
                contentDescription = preSpeedUpAccessibilityText(symptomName, pollenValue, lang)
            },
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = pollenValue.indicator.icon, fontSize = EmojiSize.Row)
            Spacer(Modifier.width(Spacing.sm))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = pollenValue.indicator.displayName(lang),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(6.dp))
                    val percentage = if (pollenValue.exposedCount > 0) {
                        (pollenValue.totalCount * 100 / pollenValue.exposedCount)
                    } else 0
                    Text(
                        text = "${pollenValue.totalCount}/${pollenValue.exposedCount} ($percentage%)",
                        style = MaterialTheme.typography.labelExtraSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FlowRow(
                    verticalArrangement = Arrangement.Center,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    val mark = PollenSeverity.fromMeasured(pollenValue.averageValue, pollenValue.indicator).levelMark()
                    Text(
                        text = if (mark.isEmpty()) "$formattedValue $unit" else "$formattedValue $unit $mark",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = preSpeedUpPollenValueColor(pollenValue.averageValue, pollenValue.indicator),
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    if (pollenValue.medicatedCount > 0 || pollenValue.nonMedicatedCount > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        ) {
                            if (pollenValue.medicatedCount > 0) {
                                Text(text = "💊", fontSize = EmojiSize.Legend)
                                Spacer(Modifier.width(Spacing.xxs))
                                Text(
                                    text = pollenValue.medicatedCount.toString(),
                                    style = MaterialTheme.typography.labelExtraSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                                if (pollenValue.nonMedicatedCount > 0) Spacer(Modifier.width(Spacing.xs))
                            }
                            if (pollenValue.nonMedicatedCount > 0) {
                                Text(text = "🧪", fontSize = EmojiSize.Legend)
                                Spacer(Modifier.width(Spacing.xxs))
                                Text(
                                    text = pollenValue.nonMedicatedCount.toString(),
                                    style = MaterialTheme.typography.labelExtraSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun preSpeedUpPollenValueColor(value: Float, indicator: PollenIndicator): Color =
    PollenSeverity.fromMeasured(value, indicator).color
