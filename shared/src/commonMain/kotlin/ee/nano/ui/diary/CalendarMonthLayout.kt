package ee.nano.ui.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ee.nano.ui.theme.AppIcons
import ee.nano.ui.common.MonthNavigationHeader
import ee.nano.ui.common.describedByParent
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

@Composable
internal fun BoxScope.WeekdayLabel(label: String, describedByCell: Boolean, modifier: Modifier = Modifier) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_SECONDARY),
        modifier = modifier
            .align(Alignment.CenterStart)
            .padding(start = Spacing.md)
            .describedByParent(describedByCell)
    )
}

internal const val CALENDAR_MONTH_VIEW_TAG = "calendar-month-view"
internal const val CALENDAR_WEEK_VIEW_TAG = "calendar-week-view"
internal const val CALENDAR_WEEK_LABEL_TAG = "calendar-week-label"

private const val EDGE_NONE = 0
private const val EDGE_FIRST = 1
private const val EDGE_LAST = 2

@Composable
internal fun CalendarMonthLayout(
    state: CalendarUiState.Ready,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onMonthSelected: ((year: Int, month: Int) -> Unit)?,
    modifier: Modifier = Modifier,
    dayCell: @Composable (day: CalendarDay, modifier: Modifier, weekdayLabel: String?) -> Unit
) {
    val lang = LocalAppLanguage.current
    val regularPadding = if (rememberIsCompactHeight()) SymptomCalendarDefaults.SCREEN_PADDING_COMPACT_HEIGHT
                         else SymptomCalendarDefaults.SCREEN_PADDING
    var arrivalEdge by rememberSaveable { mutableIntStateOf(EDGE_NONE) }
    val currentOnPrev by rememberUpdatedState(onPrev)
    val currentOnNext by rememberUpdatedState(onNext)
    val changeMonth = { edge: Int, move: () -> Unit ->
        arrivalEdge = edge
        move()
    }
    val swipeToPrevMonth = { changeMonth(EDGE_NONE, currentOnPrev) }
    val swipeToNextMonth = { changeMonth(EDGE_NONE, currentOnNext) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val fit = calendarFit(maxWidth, regularPadding)
        Column(
            modifier = Modifier.padding(horizontal = fit.sidePadding),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            MonthNavigationHeader(
                year = state.year,
                month = state.month,
                monthLabel = DateUtils.formatMonthLabel(state.year, state.month, lang),
                onPrev = { changeMonth(EDGE_NONE, onPrev) },
                onNext = { changeMonth(EDGE_NONE, onNext) },
                onMonthSelected = { y, m -> changeMonth(EDGE_NONE) { onMonthSelected?.invoke(y, m) } }
            )
            val weekdays = AppStrings.weekdays(lang)
            val weeks = state.days.chunked(DAYS_PER_WEEK)
            if (!fit.weekView) {
                MonthDays(weeks, weekdays, Modifier.monthSwipe(onPrev = swipeToPrevMonth, onNext = swipeToNextMonth), dayCell)
            } else if (weeks.isNotEmpty()) {
                CalendarWeekPager(
                    state = state,
                    weeks = weeks,
                    weekdays = weekdays,
                    arrivalEdge = arrivalEdge,
                    onPrevMonth = { changeMonth(EDGE_LAST, onPrev) },
                    onNextMonth = { changeMonth(EDGE_FIRST, onNext) },
                    dayCell = dayCell
                )
            }
        }
    }
}

@Composable
private fun CalendarWeekPager(
    state: CalendarUiState.Ready,
    weeks: List<List<CalendarDay>>,
    weekdays: List<String>,
    arrivalEdge: Int,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    dayCell: @Composable (day: CalendarDay, modifier: Modifier, weekdayLabel: String?) -> Unit
) {
    val lang = LocalAppLanguage.current
    var weekIndex by rememberSaveable(state.year, state.month) {
        mutableIntStateOf(openingWeek(weeks, arrivalEdge))
    }
    val index = weekIndex.coerceIn(0, weeks.lastIndex)
    val week = weeks[index]
    val toPrevWeek = {
        if (index > 0) {
            weekIndex = index - 1
        } else {
            onPrevMonth()
        }
    }
    val toNextWeek = {
        if (index < weeks.lastIndex) {
            weekIndex = index + 1
        } else {
            onNextMonth()
        }
    }
    val currentToPrevWeek by rememberUpdatedState(toPrevWeek)
    val currentToNextWeek by rememberUpdatedState(toNextWeek)
    WeekNavigationRow(
        label = weekRangeLabel(week, lang),
        onPrev = toPrevWeek,
        onNext = toNextWeek
    )
    Column(
        Modifier
            .testTag(CALENDAR_WEEK_VIEW_TAG)
            .monthSwipe(onPrev = { currentToPrevWeek() }, onNext = { currentToNextWeek() })
    ) {
        week.forEachIndexed { i, day ->
            if (!day.isPadding) dayCell(day, Modifier, weekdays[i])
        }
    }
}

@Composable
private fun MonthDays(
    weeks: List<List<CalendarDay>>,
    weekdays: List<String>,
    modifier: Modifier = Modifier,
    dayCell: @Composable (day: CalendarDay, modifier: Modifier, weekdayLabel: String?) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        weekdays.forEach { d ->
            Text(
                text = d,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_MUTED),
                modifier = Modifier.weight(1f)
            )
        }
    }
    Column(Modifier.testTag(CALENDAR_MONTH_VIEW_TAG).then(modifier)) {
        weeks.forEach { week ->
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)) {
                week.forEach { day -> dayCell(day, Modifier.weight(1f).fillMaxHeight(), null) }
                repeat(DAYS_PER_WEEK - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private val MONTH_SWIPE_DISTANCE = 56.dp
private val MONTH_SWIPE_VELOCITY = 400.dp

internal fun calendarSwipeStep(dragDistance: Float, velocity: Float, distanceThreshold: Float, velocityThreshold: Float): Int = when {
    dragDistance <= -distanceThreshold || (dragDistance < 0f && velocity <= -velocityThreshold) -> 1
    dragDistance >= distanceThreshold || (dragDistance > 0f && velocity >= velocityThreshold) -> -1
    else -> 0
}

internal fun Modifier.monthSwipe(onPrev: () -> Unit, onNext: () -> Unit): Modifier = pointerInput(Unit) {
    val tracker = VelocityTracker()
    var dragged = 0f
    detectHorizontalDragGestures(
        onDragStart = {
            dragged = 0f
            tracker.resetTracking()
        },
        onDragCancel = { dragged = 0f },
        onDragEnd = {
            val step = calendarSwipeStep(
                dragDistance = dragged,
                velocity = tracker.calculateVelocity().x,
                distanceThreshold = MONTH_SWIPE_DISTANCE.toPx(),
                velocityThreshold = MONTH_SWIPE_VELOCITY.toPx()
            )
            if (step < 0) onPrev() else if (step > 0) onNext()
        }
    ) { change, dragAmount ->
        change.consume()
        dragged += dragAmount
        tracker.addPointerInputChange(change)
    }
}

private fun openingWeek(weeks: List<List<CalendarDay>>, arrivalEdge: Int): Int = when (arrivalEdge) {
    EDGE_FIRST -> 0
    EDGE_LAST -> weeks.lastIndex
    else -> weeks.indexOfFirst { week -> week.any { it.isToday && !it.isPadding } }.coerceAtLeast(0)
}

internal fun weekRangeLabel(week: List<CalendarDay>, lang: AppLanguage): String {
    val days = week.filterNot(CalendarDay::isPadding).map(CalendarDay::dayNum)
    if (days.isEmpty()) return ""
    val dot = if (lang == AppLanguage.EN) "" else "."
    return if (days.first() == days.last()) "${days.first()}$dot" else "${days.first()}$dot–${days.last()}$dot"
}

@Composable
private fun WeekNavigationRow(label: String, onPrev: () -> Unit, onNext: () -> Unit) {
    val lang = LocalAppLanguage.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(onClick = onPrev) {
            Icon(AppIcons.ChevronLeft, contentDescription = AppStrings.get("calendar.prev_week", lang))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).testTag(CALENDAR_WEEK_LABEL_TAG)
        )
        IconButton(onClick = onNext) {
            Icon(AppIcons.ChevronRight, contentDescription = AppStrings.get("calendar.next_week", lang))
        }
    }
}
