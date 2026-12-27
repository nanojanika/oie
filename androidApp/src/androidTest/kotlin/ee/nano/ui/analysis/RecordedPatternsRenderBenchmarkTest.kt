package ee.nano.ui.analysis

import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import ee.nano.RenderBenchmark
import ee.nano.domain.analysis.AllergenCount
import ee.nano.domain.analysis.CorrelationResult
import ee.nano.domain.analysis.CorrelationStrength
import ee.nano.domain.analysis.DayValue
import ee.nano.domain.analysis.IndicatorCorrelation
import ee.nano.domain.analysis.PollenValueSummary
import ee.nano.domain.analysis.SymptomFrequency
import ee.nano.domain.analysis.SymptomPollenSummary
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.ComparisonEvidence
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.domain.model.MedicationCohort
import ee.nano.domain.model.MedicationCohortStats
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PollenComparison
import ee.nano.domain.model.SymptomDayCount
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.analysis.speedupbaseline.CorrelationResultCard as FrozenSpeedUpCorrelationResultCard
import ee.nano.ui.theme.SeverityHigh
import ee.nano.ui.theme.SeverityLow
import ee.nano.ui.theme.SeverityModerate
import ee.nano.ui.theme.SeverityVeryHigh
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import java.time.LocalDate
import java.util.Locale.ROOT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test


@RenderBenchmark
class RecordedPatternsRenderBenchmarkTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun recordedPatternsCandidateRemainsWithinAcceptedRatio() {
        check(RUNS_PER_SIDE >= 2 && RUNS_PER_SIDE % 2 == 0) { "RUNS_PER_SIDE must be even and at least 2" }
        val fixture = Fixture.create()
        assertEquals(90, fixture.effectiveness.timeline.size)
        assertEquals(PollenIndicator.entries.size, fixture.effectiveness.pollenComparisons.size)
        assertEquals(PollenIndicator.entries.size, fixture.correlation.markedDayPollenValues.size)
        assertEquals(PollenIndicator.entries.size, fixture.correlation.allergySymptomPollenValues.single().pollenValues.size)
        assertEquals(
            setOf(PollenSeverity.LOW, PollenSeverity.MODERATE, PollenSeverity.HIGH),
            fixture.correlation.markedDayPollenValues.map { PollenSeverity.fromMeasured(it.averageValue, it.indicator) }.toSet()
        )

        val mode = mutableIntStateOf(HIDDEN)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 1f),
                LocalAppLanguage provides AppLanguage.ET
            ) {
                MaterialTheme {
                    when (mode.intValue) {
                        BASELINE -> TimedCard(BASELINE_TAG) {
                            FrozenSpeedUpCorrelationResultCard(
                                result = fixture.correlation,
                                timelineState = EffectivenessTimelineUiState.Success(fixture.effectiveness),
                                selectedEvidence = null,
                                onTimelineRetry = {},
                                onTimelineDayClick = {}
                            )
                        }
                        CANDIDATE -> TimedCard(CANDIDATE_TAG) {
                            CorrelationResultCard(
                                result = fixture.correlation,
                                timelineState = EffectivenessTimelineUiState.Success(fixture.effectiveness),
                                selectedEvidence = null,
                                onTimelineRetry = {},
                                onTimelineDayClick = {}
                            )
                        }
                        PRE_REWORK -> TimedCard(PRE_REWORK_TAG) { PreReworkCorrelationResultCard(fixture.correlation) }
                    }
                }
            }
        }

        val cold = ORDERS[0].associateWith { side ->
            activate(mode, side).also { if (side != PRE_REWORK) assertWholeCardShown(side) }
        }
        repeat(WARM_UP_RUNS) { round -> ORDERS[round % ORDERS.size].forEach { activate(mode, it) } }
        val runs = SIDES.associateWith { mutableListOf<RenderTiming>() }
        repeat(RUNS_PER_SIDE) { round ->
            ORDERS[round % ORDERS.size].forEach { side -> runs.getValue(side) += activate(mode, side) }
        }

        val baselineMedian = runs.getValue(BASELINE).medianMs { it.totalNanos }
        val candidateMedian = runs.getValue(CANDIDATE).medianMs { it.totalNanos }
        val preReworkMedian = runs.getValue(PRE_REWORK).medianMs { it.totalNanos }
        val ratio = candidateMedian / baselineMedian
        val metrics = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
        Log.i(
            TAG,
            "device=${Build.MODEL} sdk=${Build.VERSION.SDK_INT} density=${metrics.density} " +
                "display=${metrics.widthPixels}x${metrics.heightPixels} window=${WINDOW_WIDTH.value.toInt()}x${WINDOW_HEIGHT.value.toInt()}dp " +
                "baseline=$BASELINE_RECORD method=composition_layout fixture=recorded_patterns_90_day_v2 " +
                "warmups=$WARM_UP_RUNS runsPerSide=$RUNS_PER_SIDE " +
                SIDES.joinToString(" ") { side ->
                    "${NAMES.getValue(side)}Runs=${runs.getValue(side).joinToString(",") { (it.totalNanos / NANOS_PER_MS).format() }} " +
                        "${NAMES.getValue(side)}Parts=${runs.getValue(side).partsMs()} " +
                        "${NAMES.getValue(side)}ColdMs=${(cold.getValue(side).totalNanos / NANOS_PER_MS).format()}"
                } +
                " baselineMedianMs=${baselineMedian.format()} candidateMedianMs=${candidateMedian.format()} " +
                "preReworkMedianMs=${preReworkMedian.format()} ratio=${ratio.format()} limit=$MAX_RATIO " +
                "recordRatioVsPreRework=${(candidateMedian / preReworkMedian).format()}"
        )
        assertTrue(
            "Recorded-patterns median ratio ${ratio.format()} exceeds $MAX_RATIO",
            ratio <= MAX_RATIO
        )
    }

    private fun activate(mode: MutableState<Int>, side: Int): RenderTiming {
        val tag = TAGS.getValue(side)
        composeRule.runOnIdle { mode.value = HIDDEN }
        composeRule.runOnIdle {
            timing = RenderTiming()
            mode.value = side
        }
        composeRule.onNodeWithTag(tag).assertExists()
        if (side != PRE_REWORK) {
            composeRule.onNodeWithTag("medication-comparison-ready").assertExists()
            composeRule.onNodeWithTag("recorded-patterns-timeline-ready").assertExists()
        }
        return composeRule.runOnIdle {
            val run = timing
            check(run.compositionNanos > 0 && run.measureNanos > 0 && run.placeNanos > 0) { "$tag not timed: $run" }
            check(run.measureCalls == 1) { "$tag measured ${run.measureCalls} times: $run" }
            check(run.cardPlacedInPlace == 1 && run.cardPlaced == 1) { "$tag placed outside the timed placement: $run" }
            run
        }
    }

    private fun assertWholeCardShown(side: Int) {
        composeRule.onNodeWithTag("symptom-pollen-section-markedDay").assertExists()
        composeRule.onNodeWithTag("symptom-pollen-section-symptom-1").assertExists()
        val config = composeRule.onNodeWithTag(LIST_TAG).fetchSemanticsNode().config
        val items = config[SemanticsProperties.CollectionInfo].rowCount
        val scroll = config[SemanticsProperties.VerticalScrollAxisRange]
        if (items != LAZY_ITEMS || scroll.value() != 0f || scroll.maxValue() != 0f) {
            fail(
                "${NAMES.getValue(side)}: the window must show all $LAZY_ITEMS items without scrolling; " +
                    "items=$items scroll=${scroll.value()}/${scroll.maxValue()}"
            )
        }
    }

    @Composable
    private fun TimedCard(tag: String, card: @Composable () -> Unit) {
        val run = timing
        val compositionStart = remember(run) { SystemClock.elapsedRealtimeNanos() }
        SideEffect {
            if (run.compositionNanos == 0L) run.compositionNanos = SystemClock.elapsedRealtimeNanos() - compositionStart
        }
        Layout(
            content = {
                Box(
                    Modifier
                        .requiredSize(WINDOW_WIDTH, WINDOW_HEIGHT)
                        .testTag(tag)
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                run.cardPlaced++
                                placeable.place(0, 0)
                            }
                        }
                ) { card() }
            }
        ) { measurables, constraints ->
            run.measureCalls++
            val measureStart = SystemClock.elapsedRealtimeNanos()
            val content = measurables.single().measure(constraints)
            if (run.measureNanos == 0L) run.measureNanos = SystemClock.elapsedRealtimeNanos() - measureStart
            layout(content.width, content.height) {
                val placedBefore = run.cardPlaced
                val placeStart = SystemClock.elapsedRealtimeNanos()
                content.place(0, 0)
                if (run.placeNanos == 0L) {
                    run.placeNanos = SystemClock.elapsedRealtimeNanos() - placeStart
                    run.cardPlacedInPlace = run.cardPlaced - placedBefore
                }
            }
        }
    }

    @Composable
    private fun PreReworkCorrelationResultCard(result: CorrelationResult) {
        check(LocalAppLanguage.current == AppLanguage.ET) { "the baseline's strings are frozen in Estonian" }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Card(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    PreReworkDominantTriggerHeader(result)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Text(text = "Sümptomid õietolmu päevadel", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    result.allergyImpacts.forEach { PreReworkPollenSymptomRow(it) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Text(text = "Enesetunne õietolmu päevadel", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    result.markedDayCorrelations.forEach { PreReworkIndicatorCorrelationRow(it) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    PreReworkColorLegend()
                    if (result.symptomFrequency.isNotEmpty() || result.markedDayCount > 0) {
                        val wellbeingItem = if (result.markedDayCount > 0) ("❌" to "Enesetunne") to result.markedDayCount else null
                        val symptomItems = result.symptomFrequency
                            .map { (it.symptom.icon to it.symptom.nameEt) to it.totalCount }
                            .sortedByDescending { it.second }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        PreReworkFrequencySection("Sümptomid ja enesetunne", wellbeingItem, symptomItems)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Kuidas seoseid leitakse?",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = PRE_REWORK_LOGIC_DESC,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun PreReworkDominantTriggerHeader(result: CorrelationResult) {
        val lang = LocalAppLanguage.current
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = "Peamine seos", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            val triggers = result.dominantTriggers
            val triggerText = when {
                triggers.isEmpty() -> "Puudub"
                result.dominantCount == 1 && triggers.size > 3 -> "Mitmed tegurid (${"{count} päeva".replace("{count}", "1")})"
                else -> {
                    val names = triggers.joinToString(", ") { it.displayName(lang) }
                    "$names (${"{count} päeva".replace("{count}", result.dominantCount.toString())})"
                }
            }
            Text(
                text = triggerText,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Sümptomitega päevi: {days} / {total}"
                    .replace("{days}", result.totalSymptomDays.toString())
                    .replace("{total}", result.totalDays.toString()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun PreReworkPollenSymptomRow(correlation: IndicatorCorrelation) {
        val lang = LocalAppLanguage.current
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(text = correlation.indicator?.icon ?: "❓", fontSize = 20.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = correlation.indicator?.displayName(lang) ?: "Unknown",
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = correlation.overlapCount.toString(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = preReworkColorForAverage(correlation.overlapCount, correlation.markedDayAvg)
                )
            }
            if (correlation.symptomFrequencies.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    correlation.symptomFrequencies.forEach { (symptom, count) ->
                        Row(
                            modifier = Modifier
                                .background(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = symptom.icon, fontSize = 16.sp)
                            Spacer(Modifier.width(4.dp))
                            Text(text = "x$count", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun PreReworkIndicatorCorrelationRow(correlation: IndicatorCorrelation) {
        val lang = LocalAppLanguage.current
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(text = correlation.indicator?.icon ?: "❓", fontSize = 20.sp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = correlation.indicator?.displayName(lang) ?: "Unknown",
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = correlation.overlapCount.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = preReworkColorForAverage(correlation.overlapCount, correlation.markedDayAvg)
            )
        }
    }

    @Composable
    private fun preReworkColorForAverage(overlapCount: Int, avg: Float): Color = when {
        overlapCount == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        avg <= 10f -> SeverityLow
        avg <= 100f -> SeverityModerate
        avg <= 500f -> SeverityHigh
        else -> SeverityVeryHigh
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun PreReworkColorLegend() {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = "Värvide tähendus", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text(text = PRE_REWORK_LEGEND_DESC, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PreReworkLegendItem(SeverityLow, "Madal kontsentratsioon (kuni 10 tk/m³)")
                PreReworkLegendItem(SeverityModerate, "Mõõdukas kontsentratsioon (10–100 tk/m³)")
                PreReworkLegendItem(SeverityHigh, "Kõrge kontsentratsioon (> 100 tk/m³)")
            }
        }
    }

    @Composable
    private fun PreReworkLegendItem(color: Color, text: String) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(12.dp).background(color, RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(6.dp))
            Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    @Composable
    private fun PreReworkFrequencySection(
        title: String,
        wellbeingItem: Pair<Pair<String, String>, Int>?,
        symptomItems: List<Pair<Pair<String, String>, Int>>
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (wellbeingItem != null) {
                val (info, count) = wellbeingItem
                PreReworkFrequencyRow(info.first, info.second, count)
                if (symptomItems.isNotEmpty()) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp, horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        thickness = 0.5.dp
                    )
                }
            }
            symptomItems.take(if (wellbeingItem != null) 4 else 5).forEach { (info, count) ->
                PreReworkFrequencyRow(info.first, info.second, count)
            }
        }
    }

    @Composable
    private fun PreReworkFrequencyRow(icon: String, name: String, count: Int) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = icon, modifier = Modifier.size(24.dp), textAlign = TextAlign.Center)
                Spacer(Modifier.width(8.dp))
                Text(text = name, style = MaterialTheme.typography.bodyMedium)
            }
            Text(text = count.toString(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
        }
    }

    private class RenderTiming {
        var compositionNanos = 0L
        var measureNanos = 0L
        var placeNanos = 0L
        var measureCalls = 0
        var cardPlaced = 0
        var cardPlacedInPlace = 0
        val totalNanos get() = compositionNanos + measureNanos + placeNanos
        override fun toString() =
            "composition=$compositionNanos measure=$measureNanos place=$placeNanos measureCalls=$measureCalls " +
                "cardPlaced=$cardPlaced cardPlacedInPlace=$cardPlacedInPlace"
    }

    private var timing = RenderTiming()

    private fun List<RenderTiming>.medianMs(part: (RenderTiming) -> Long): Double {
        require(isNotEmpty()) { "no runs" }
        val sorted = map { part(it) / NANOS_PER_MS }.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2.0
    }

    private fun List<RenderTiming>.partsMs() =
        "composition:${medianMs { it.compositionNanos }.format()}" +
            "/measure:${medianMs { it.measureNanos }.format()}" +
            "/place:${medianMs { it.placeNanos }.format()}"

    private fun Double.format() = "%.3f".format(ROOT, this)

    private data class Fixture(
        val correlation: CorrelationResult,
        val effectiveness: EffectivenessAnalysis
    ) {
        companion object {
            fun create(): Fixture {
                val dates = (0L until 90L).map { LocalDate.of(2026, 5, 16).plusDays(it).toString() }
                val symptom = SymptomRecord(id = 1, nameEt = "Aevastamine", icon = "🤧")
                val correlations = PollenIndicator.entries.mapIndexed { index, indicator ->
                    IndicatorCorrelation(
                        indicatorId = indicator.id,
                        indicator = indicator,
                        strength = CorrelationStrength.MODERATE,
                        overlapCount = 30 + index,
                        overlapRatio = (30f + index) / 90f,
                        markedDayAvg = 24f + index,
                        nonMarkedDayAvg = 12f + index,
                        ratio = 2f,
                        dataPoints = dates.mapIndexed { day, date -> DayValue(date, ((day + index) % 80 + 1).toFloat()) },
                        symptomFrequencies = listOf(SymptomDayCount(symptom, 30))
                    )
                }
                fun pollenValues(days: Int, medicated: Int) = PollenIndicator.entries.mapIndexed { index, indicator ->
                    val total = days - 2 * index
                    val medicatedCount = minOf(medicated, total) - index
                    PollenValueSummary(
                        indicator = indicator,
                        averageValue = 3.5f + index * 41.25f,
                        totalCount = total,
                        medicatedCount = medicatedCount,
                        nonMedicatedCount = total - medicatedCount,
                        exposedCount = 80,
                        medicatedExposedCount = 40,
                        nonMedicatedExposedCount = 40
                    )
                }
                val correlation = CorrelationResult(
                    markedDayCorrelations = correlations,
                    allergyImpacts = correlations,
                    dominantTriggers = PollenIndicator.entries.toList(),
                    dominantStrength = CorrelationStrength.MODERATE,
                    dominantCount = 30,
                    symptomFrequency = listOf(SymptomFrequency(symptom, 45, 20, 25)),
                    allergenFrequency = listOf(AllergenCount("Dust", AllergenCategory.DUST, 30)),
                    timeOfDayPattern = emptyMap(),
                    totalEntries = 90,
                    totalSymptomDays = 45,
                    totalDays = 90,
                    markedDayCount = 30,
                    markedDayMedicatedCount = 10,
                    markedDayNonMedicatedCount = 20,
                    isPollenDataAvailable = true,
                    markedDayPollenValues = pollenValues(days = 30, medicated = 10),
                    allergySymptomPollenValues = listOf(
                        SymptomPollenSummary(symptom, pollenValues(days = 45, medicated = 20), totalCount = 45, medicatedCount = 20, nonMedicatedCount = 25)
                    )
                )
                val timeline = dates.mapIndexed { index, date ->
                    val indicator = PollenIndicator.entries[index % PollenIndicator.entries.size]
                    DailyEffectiveness(
                        date = date,
                        dominantPollen = indicator,
                        pollenSeverity = PollenSeverity.MODERATE,
                        hasSymptoms = index % 3 == 0,
                        symptoms = if (index % 3 == 0) listOf(SymptomRecord(nameEt = symptom.nameEt, icon = "🤧")) else emptyList(),
                        isMedicationDay = index % 2 == 0,
                        medications = if (index % 2 == 0) listOf(MedicationRecord(name = "Test medication")) else emptyList(),
                        pollenMeasurements = PollenIndicator.entries.associateWith { ((index + it.id) % 80 + 1).toFloat() }
                    )
                }
                val comparisons = PollenIndicator.entries.map { indicator ->
                    val medExposed = dates.filterIndexed { index, _ -> index % 2 == 0 }.toSet()
                    val nonMedExposed = dates.filterIndexed { index, _ -> index % 2 != 0 }.toSet()
                    val medOverlap = medExposed.filterIndexed { index, _ -> index % 3 == 0 }.toSet()
                    val nonMedOverlap = nonMedExposed.filterIndexed { index, _ -> index % 3 == 0 }.toSet()
                    val medStats = MedicationCohortStats(
                        MedicationCohort.MEDICATION,
                        medOverlap.size,
                        medExposed.size,
                        medOverlap.size.toFloat() / medExposed.size,
                        medExposed,
                        medOverlap
                    )
                    val nonMedStats = MedicationCohortStats(
                        MedicationCohort.NON_MEDICATION,
                        nonMedOverlap.size,
                        nonMedExposed.size,
                        nonMedOverlap.size.toFloat() / nonMedExposed.size,
                        nonMedExposed,
                        nonMedOverlap
                    )
                    PollenComparison(
                        indicator,
                        ComparisonEvidence.Comparable(medStats, nonMedStats)
                    )
                }
                return Fixture(correlation, EffectivenessAnalysis(timeline, comparisons))
            }
        }
    }

    private companion object {
        const val TAG = "REWORK_BENCHMARK"
        const val BASELINE_RECORD = "speed-up"

        val BASELINE_SOURCES_SHA256 = mapOf(
            "ui/analysis/CorrelationContent.kt" to "62f52c69d8405fabb535152e69989250aa0e3867422ff1fa8d8e54aadab6ef11",
            "ui/analysis/SymptomPollenValues.kt" to "c34bd0a9474ac99d868ddbb6312b4267902046a8c5c13f3a12accbf1999cce29",
            "ui/analysis/components/MedicationComparisonOverview.kt" to "546d43b0cd4bf815eef158cb604444420b529ee6d5282ef729dae950a9039148",
            "ui/analysis/components/EffectivenessTimeline.kt" to "70491c5fdc3d52c01bd2dae169db4c5fae21064f6448fa703910b7dc089b3d22",
            "ui/analysis/components/TimelineColumn.kt" to "e9b20ee9760e953f6b78c546d0888c81f40a4b8a00332aa6431efba86a75c8cd"
        )
        const val PRE_REWORK_RECORD = "5e92cb0"

        const val PRE_REWORK_SOURCE_SHA256 = "624d421c1541f201473325e954429865428c2f179e36d22a4bbf2ee73a35bea7"
        const val PRE_REWORK_LOGIC_DESC =
            "Märgitud sümptomeid on võrreldud õietolmu tasemetega ning esile on toodud kattuvustega päevad. " +
                "Kattuvused võivad viidata võimalikele seostele, kuid ei tõenda, et sümptomid olid põhjustatud õietolmust."
        const val PRE_REWORK_LEGEND_DESC =
            "Numbrid näitavad, mitmel päeval langesid kokku sümptomid ja õietolm. " +
                "Värv väljendab õietolmu keskmist kontsentratsiooni neil päevil:"
        const val WARM_UP_RUNS = 10

        const val RUNS_PER_SIDE = 40
        const val NANOS_PER_MS = 1_000_000.0
        const val MAX_RATIO = 1.15
        const val HIDDEN = 0
        const val BASELINE = 1
        const val CANDIDATE = 2
        const val PRE_REWORK = 3
        const val BASELINE_TAG = "recorded-patterns-baseline-ready"
        const val CANDIDATE_TAG = "recorded-patterns-candidate-ready"
        const val PRE_REWORK_TAG = "recorded-patterns-pre-rework-ready"
        const val LIST_TAG = "recorded-patterns-ready-list"
        const val LAZY_ITEMS = 3

        val WINDOW_WIDTH = 411.dp
        val WINDOW_HEIGHT = 6000.dp
        val SIDES = listOf(BASELINE, CANDIDATE, PRE_REWORK)
        val TAGS = mapOf(BASELINE to BASELINE_TAG, CANDIDATE to CANDIDATE_TAG, PRE_REWORK to PRE_REWORK_TAG)
        val NAMES = mapOf(BASELINE to "baseline", CANDIDATE to "candidate", PRE_REWORK to "preRework")

        val ORDERS = listOf(
            listOf(BASELINE, CANDIDATE, PRE_REWORK),
            listOf(CANDIDATE, BASELINE, PRE_REWORK),
            listOf(PRE_REWORK, BASELINE, CANDIDATE),
            listOf(PRE_REWORK, CANDIDATE, BASELINE),
            listOf(BASELINE, PRE_REWORK, CANDIDATE),
            listOf(CANDIDATE, PRE_REWORK, BASELINE)
        )
    }
}
