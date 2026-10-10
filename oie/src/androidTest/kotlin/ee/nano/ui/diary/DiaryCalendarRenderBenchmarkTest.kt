package ee.nano.ui.diary

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.enum.OieSeverity
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.SymptomMarkColor
import ee.nano.ui.theme.color
import java.util.Locale.ROOT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DiaryCalendarRenderBenchmarkTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun symptomCalendarCandidateRemainsWithinAcceptedRatio() {
        val mode = mutableIntStateOf(HIDDEN)
        val days = fixtureDays()
        composeRule.setContent {
            MaterialTheme {
                when (mode.intValue) {
                    BASELINE -> BaselineCalendar(days)
                    CANDIDATE -> CandidateCalendar(days)
                }
            }
        }

        activate(mode, BASELINE, BASELINE_TAG)
        activate(mode, CANDIDATE, CANDIDATE_TAG)
        composeRule.runOnIdle {
            assertEquals("the candidate's window must be a portrait phone's: $candidateLayout", PORTRAIT_PHONE_LAYOUT, candidateLayout)
        }
        repeat(WARM_UP_RUNS) {
            activate(mode, BASELINE, BASELINE_TAG)
            activate(mode, CANDIDATE, CANDIDATE_TAG)
        }
        val baselineRuns = mutableListOf<RenderTiming>()
        val candidateRuns = mutableListOf<RenderTiming>()
        repeat(MEASURED_RUNS) { index ->
            if (index % 2 == 0) {
                baselineRuns += activate(mode, BASELINE, BASELINE_TAG)
                candidateRuns += activate(mode, CANDIDATE, CANDIDATE_TAG)
            } else {
                candidateRuns += activate(mode, CANDIDATE, CANDIDATE_TAG)
                baselineRuns += activate(mode, BASELINE, BASELINE_TAG)
            }
        }

        val baselineMedian = baselineRuns.medianMs { it.totalNanos }
        val candidateMedian = candidateRuns.medianMs { it.totalNanos }
        val ratio = candidateMedian / baselineMedian
        Log.i(
            TAG,
            "baselineCommit=$BASELINE_COMMIT baselineSource=$BASELINE_SOURCE_SHA256 " +
                "method=composition_layout fixture=symptom_calendar_35_days warmups=$WARM_UP_RUNS runsPerSide=${MEASURED_RUNS / 2} " +
                "baselineRuns=${baselineRuns.joinToString(",") { (it.totalNanos / NANOS_PER_MS).format() }} " +
                "candidateRuns=${candidateRuns.joinToString(",") { (it.totalNanos / NANOS_PER_MS).format() }} " +
                "baselineParts=${baselineRuns.partsMs()} candidateParts=${candidateRuns.partsMs()} " +
                "baselineMedianMs=${baselineMedian.format()} candidateMedianMs=${candidateMedian.format()} " +
                "ratio=${ratio.format()} limit=$MAX_RATIO"
        )
        assertTrue(
            "Symptom-calendar median ratio ${ratio.format()} exceeds $MAX_RATIO",
            ratio <= MAX_RATIO
        )
    }

    private fun activate(mode: MutableState<Int>, value: Int, readyTag: String): RenderTiming {
        composeRule.runOnIdle { mode.value = HIDDEN }
        composeRule.runOnIdle {
            timing = RenderTiming()
            mode.value = value
        }
        composeRule.onNodeWithTag(readyTag).assertExists()
        return composeRule.runOnIdle {
            val run = timing
            check(run.compositionNanos > 0 && run.measureNanos > 0 && run.placeNanos > 0) { "$readyTag not timed: $run" }
            check(run.rowsPlacedInPlace == WEEKS) { "$readyTag placed ${run.rowsPlacedInPlace} of $WEEKS rows in the timed placement: $run" }
            run
        }
    }

    @Composable
    private fun CandidateCalendar(days: List<CalendarDay>) {
        ProvideAppWindow {
            candidateLayout = rememberCalendarCellLayout()
            CalendarRows(days, CANDIDATE_TAG) { day ->
                SymptomDayCell(
                    day = day,
                    isMarked = day.dayNum % 3 == 0,
                    modifier = Modifier.weight(1f),
                    onClick = {},
                    onLongClick = {}
                )
            }
        }
    }

    @Composable
    private fun BaselineCalendar(days: List<CalendarDay>) {
        CalendarRows(days, BASELINE_TAG) { day ->
            val marked = day.dayNum % 3 == 0
            Box(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(0.85f)
                    .padding(2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (marked) SymptomMarkColor.copy(alpha = 0.15f) else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable(onClick = {}),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (marked) MARKED_DAY_ICON else day.dayNum.toString(),
                        fontSize = if (marked) 14.sp else MaterialTheme.typography.bodySmall.fontSize,
                        color = if (marked) SymptomMarkColor else MaterialTheme.colorScheme.onSurface
                    )
                    if (day.oieMaxSeverity != OieSeverity.NONE) {
                        Box(
                            Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(day.oieMaxSeverity.color)
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun CalendarRows(
        days: List<CalendarDay>,
        tag: String,
        cell: @Composable RowScope.(CalendarDay) -> Unit
    ) {
        val run = timing
        val compositionStart = remember(run) { SystemClock.elapsedRealtimeNanos() }
        SideEffect {
            if (run.compositionNanos == 0L) run.compositionNanos = SystemClock.elapsedRealtimeNanos() - compositionStart
        }
        Layout(
            content = {
                Column(Modifier.fillMaxWidth().testTag(tag)) {
                    days.chunked(DAYS_PER_WEEK).forEach { week ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .layout { measurable, constraints ->
                                    val row = measurable.measure(constraints)
                                    layout(row.width, row.height) {
                                        run.rowsPlaced++
                                        row.place(0, 0)
                                    }
                                }
                        ) { week.forEach { cell(it) } }
                    }
                }
            }
        ) { measurables, constraints ->
            val measureStart = SystemClock.elapsedRealtimeNanos()
            val rows = measurables.single().measure(constraints)
            if (run.measureNanos == 0L) run.measureNanos = SystemClock.elapsedRealtimeNanos() - measureStart
            layout(rows.width, rows.height) {
                val placedBefore = run.rowsPlaced
                val placeStart = SystemClock.elapsedRealtimeNanos()
                rows.place(0, 0)
                if (run.placeNanos == 0L) {
                    run.placeNanos = SystemClock.elapsedRealtimeNanos() - placeStart
                    run.rowsPlacedInPlace = run.rowsPlaced - placedBefore
                }
            }
        }
    }

    private fun fixtureDays() = (1..35).map { day ->
        CalendarDay(
            dateStr = "2026-09-${day.toString().padStart(2, '0')}",
            dayNum = day,
            oieMaxSeverity = if (day % 2 == 0) OieSeverity.MODERATE else OieSeverity.NONE
        )
    }

    private class RenderTiming {
        var compositionNanos = 0L
        var measureNanos = 0L
        var placeNanos = 0L
        var rowsPlaced = 0
        var rowsPlacedInPlace = 0
        val totalNanos get() = compositionNanos + measureNanos + placeNanos
        override fun toString() =
            "composition=$compositionNanos measure=$measureNanos place=$placeNanos rowsPlacedInPlace=$rowsPlacedInPlace"
    }

    private var timing = RenderTiming()
    private var candidateLayout: CalendarCellLayout? = null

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

    private companion object {
        const val TAG = "DIARY_CALENDAR_BENCHMARK"
        const val BASELINE_COMMIT = ""
        const val BASELINE_SOURCE_SHA256 = ""
        const val WARM_UP_RUNS = 10

        const val MEASURED_RUNS = 40
        const val NANOS_PER_MS = 1_000_000.0
        const val MAX_RATIO = 1.15
        const val HIDDEN = 0
        const val BASELINE = 1
        const val CANDIDATE = 2
        const val BASELINE_TAG = "diary-calendar-baseline-ready"
        const val CANDIDATE_TAG = "diary-calendar-candidate-ready"
        const val DAYS_PER_WEEK = 7
        const val WEEKS = 5
        val PORTRAIT_PHONE_LAYOUT = CalendarCellLayout(compactHeight = false, ratio = SymptomCalendarDefaults.RATIO_REGULAR)

        init {
            check(MEASURED_RUNS >= 2 && MEASURED_RUNS % 2 == 0) { "MEASURED_RUNS must be even and at least 2" }
        }
    }
}
