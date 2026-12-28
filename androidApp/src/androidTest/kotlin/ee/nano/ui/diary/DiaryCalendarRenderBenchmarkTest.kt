package ee.nano.ui.diary

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.RenderBenchmark
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.PollenSeverity
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.color
import ee.nano.ui.theme.symptomMark
import ee.nano.ui.theme.style
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import java.time.LocalDate
import java.time.Month
import java.time.Year
import java.util.Locale.ROOT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@RenderBenchmark
class DiaryCalendarRenderBenchmarkTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun symptomCalendarCandidateRemainsWithinAcceptedRatio() {
        check(MEASURED_RUNS >= 2 && MEASURED_RUNS % 2 == 0) { "MEASURED_RUNS must be even and at least 2" }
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
            "baseline=$BASELINE_RECORD baselineSource=$BASELINE_SOURCE_SHA256 " +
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

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun BaselineCalendar(days: List<CalendarDay>) {
        CalendarRows(days, BASELINE_TAG) { day ->
            val marked = day.dayNum % 3 == 0
            val lang = LocalAppLanguage.current
            val interactions = remember { MutableInteractionSource() }
            val description = if (day.isPadding) null else remember(day, lang, marked) {
                lazy(LazyThreadSafetyMode.NONE) { baselineDescription(day, lang, marked) }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(0.85f)
                    .padding(2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (marked) MaterialTheme.colorScheme.symptomMark.copy(alpha = 0.15f) else Color.Transparent)
                    .testTag("baseline-day-${day.dateStr}")
                    .then(if (day.isToday) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier)
                    .then(
                        if (day.isPadding) Modifier
                        else Modifier
                            .dayKeyboard(
                                clickable = true,
                                interactionSource = interactions,
                                focusOutline = DayFocusOutline(MaterialTheme.colorScheme.onSurface, 2.dp, 8.dp),
                                onClick = {},
                                onLongClick = {}
                            )
                            .focusable()
                            .focusProperties { canFocus = false }
                            .combinedClickable(
                                interactionSource = interactions,
                                indication = LocalIndication.current,
                                onClickLabel = AppStrings.get(if (marked) "calendar.day.unmark_action" else "calendar.day.mark_action", lang),
                                onLongClickLabel = AppStrings.get("calendar.day.note_action", lang),
                                onClick = {},
                                onLongClick = {}
                            )
                    )
                    .then(if (description == null) Modifier else Modifier.semantics { contentDescription = description.value }),
                contentAlignment = Alignment.Center
            ) {
                if (!day.isPadding) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        if (marked) {
                            val size = with(LocalDensity.current) { 14.dp.toSp() }
                            Text(
                                text = MARKED_DAY_ICON,
                                color = MaterialTheme.colorScheme.symptomMark,
                                fontSize = size,
                                lineHeight = size,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(
                                text = day.dayNum.toString(),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                                color = if (day.isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (day.pollenMaxSeverity != PollenSeverity.NONE) {
                            Box(
                                Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(day.pollenMaxSeverity.color)
                            )
                        }
                    }
                }
            }
        }
    }

    private fun baselineDescription(day: CalendarDay, lang: AppLanguage, marked: Boolean): String {
        val parts = mutableListOf(baselineFullDate(day.dateStr, lang))
        if (day.isToday) parts += AppStrings.get("forecast.day.today", lang)
        if (marked) parts += AppStrings.get("calendar.legend.symptom", lang)
        day.pollenMaxSeverity.style.a11yKey?.let { parts += AppStrings.get(it, lang) }
        listOf(
            MedicationStatus.ACTIVE to "calendar.legend.medication",
            MedicationStatus.COMPLETED to "entry.medications",
            MedicationStatus.PLANNED to "calendar.med_planned_legend"
        ).forEach { (status, key) ->
            val names = day.activeMedications.filter { it.status == status }
                .map { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
                .distinct()
            if (names.isNotEmpty()) parts += "${AppStrings.get(key, lang)}: ${names.joinToString(", ")}"
        }
        return parts.joinToString(", ")
    }

    private fun baselineFullDate(iso: String, lang: AppLanguage): String {
        check(iso.length >= 10 && (0 until 10).all { i -> if (i == 4 || i == 7) iso[i] == '-' else iso[i] in '0'..'9' }) { iso }
        fun digits(from: Int, until: Int) = (from until until).fold(0) { value, i -> value * 10 + (iso[i] - '0') }
        val year = digits(0, 4)
        val month = digits(5, 7)
        val day = digits(8, 10)
        val date = if (month in 1..12 && day in 1..31) {
            LocalDate.of(year, month, minOf(day, Month.of(month).length(Year.isLeap(year.toLong()))))
        } else {
            null
        }
        date ?: return iso
        val months = if (lang == AppLanguage.EN) DateUtils.ENGLISH_MONTHS_FULL else DateUtils.ESTONIAN_MONTHS_FULL
        val dayText = if (lang == AppLanguage.EN) "${date.dayOfMonth}" else "${date.dayOfMonth}."
        return "$dayText ${months[date.monthValue - 1]} ${date.year}"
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
            pollenMaxSeverity = if (day % 2 == 0) PollenSeverity.MODERATE else PollenSeverity.NONE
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
        const val BASELINE_RECORD = "calendar-speed-up"
        const val BASELINE_SOURCE_SHA256 = "e2eb9430e2fc2add21a7c98abaabebdd48c4e25e608af0c11a64e907f4f47f57"
        const val WARM_UP_RUNS = 10

        const val MEASURED_RUNS = 80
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
    }
}
