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
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
        repeat(WARM_UP_RUNS) {
            activate(mode, BASELINE, BASELINE_TAG)
            activate(mode, CANDIDATE, CANDIDATE_TAG)
        }
        val baselineRuns = mutableListOf<Double>()
        val candidateRuns = mutableListOf<Double>()
        repeat(MEASURED_RUNS) { index ->
            if (index % 2 == 0) {
                baselineRuns += activate(mode, BASELINE, BASELINE_TAG)
                candidateRuns += activate(mode, CANDIDATE, CANDIDATE_TAG)
            } else {
                candidateRuns += activate(mode, CANDIDATE, CANDIDATE_TAG)
                baselineRuns += activate(mode, BASELINE, BASELINE_TAG)
            }
        }

        val baselineMedian = baselineRuns.median()
        val candidateMedian = candidateRuns.median()
        val ratio = candidateMedian / baselineMedian
        Log.i(
            TAG,
            "baselineCommit=$BASELINE_COMMIT baselineSource=$BASELINE_SOURCE_SHA256 " +
                "fixture=symptom_calendar_35_days warmups=$WARM_UP_RUNS runs=$MEASURED_RUNS " +
                "baselineRuns=${baselineRuns.joinToString(",") { it.format() }} " +
                "candidateRuns=${candidateRuns.joinToString(",") { it.format() }} " +
                "baselineMedianMs=${baselineMedian.format()} candidateMedianMs=${candidateMedian.format()} " +
                "ratio=${ratio.format()} limit=$MAX_RATIO"
        )
        assertTrue(
            "Symptom-calendar median ratio ${ratio.format()} exceeds $MAX_RATIO",
            ratio <= MAX_RATIO
        )
    }

    private fun activate(mode: MutableState<Int>, value: Int, readyTag: String): Double {
        composeRule.runOnIdle { mode.value = HIDDEN }
        val started = SystemClock.elapsedRealtimeNanos()
        composeRule.runOnIdle { mode.value = value }
        composeRule.onNodeWithTag(readyTag).assertExists()
        return (SystemClock.elapsedRealtimeNanos() - started) / 1_000_000.0
    }

    @androidx.compose.runtime.Composable
    private fun CandidateCalendar(days: List<CalendarDay>) {
        ProvideAppWindow {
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

    @androidx.compose.runtime.Composable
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

    @androidx.compose.runtime.Composable
    private fun CalendarRows(
        days: List<CalendarDay>,
        tag: String,
        cell: @androidx.compose.runtime.Composable RowScope.(CalendarDay) -> Unit
    ) {
        Column(Modifier.fillMaxWidth().testTag(tag)) {
            days.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) { week.forEach { cell(it) } }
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

    private fun List<Double>.median() = sorted().let { (it[4] + it[5]) / 2.0 }
    private fun Double.format() = "%.3f".format(ROOT, this)

    private companion object {
        const val TAG = "DIARY_CALENDAR_BENCHMARK"
        const val BASELINE_COMMIT = ""
        const val BASELINE_SOURCE_SHA256 = ""
        const val WARM_UP_RUNS = 3
        const val MEASURED_RUNS = 10
        const val MAX_RATIO = 1.15
        const val HIDDEN = 0
        const val BASELINE = 1
        const val CANDIDATE = 2
        const val BASELINE_TAG = "diary-calendar-baseline-ready"
        const val CANDIDATE_TAG = "diary-calendar-candidate-ready"
    }
}
