package ee.nano.ui.common

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CalendarLocale
import androidx.compose.material3.DatePickerColors
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerFormatter
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ee.nano.ui.diary.monthSwipe
import ee.nano.ui.theme.AppIcons
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number

internal const val DATE_PICKER_WEEKDAY_ROW_TAG = "date-picker-weekday-row"
internal const val DATE_PICKER_MONTH_GRID_TAG = "date-picker-month-grid"

private const val DAYS_PER_WEEK = 7
private const val CALENDAR_ROWS = 6
private const val MONTHS_PER_YEAR = 12
private const val DAY_MILLIS = 86_400_000L
private val DAY_CELL_HEIGHT = MIN_TOUCH_TARGET
private val DAY_MARK_SIZE = 40.dp
private val WEEKDAY_ROW_HEIGHT = 40.dp
private val TODAY_OUTLINE_WIDTH = 1.dp

internal data class PickerMonth(val year: Int, val month: Int) {
    val index: Int get() = year * MONTHS_PER_YEAR + month - 1

    companion object {
        fun ofMillis(millis: Long): PickerMonth {
            val date = LocalDate.parse(DateUtils.utcMillisToIso(millis))
            return PickerMonth(date.year, date.month.number)
        }

        fun ofIndex(index: Int): PickerMonth = PickerMonth(index.floorDiv(MONTHS_PER_YEAR), index.mod(MONTHS_PER_YEAR) + 1)
    }
}

internal fun DatePickerState.showMonth(target: PickerMonth) {
    if (target.year !in yearRange) return
    DateUtils.isoToUtcMillis(LocalDate(target.year, target.month, 1).toString())?.let { displayedMonthMillis = it }
}

@Composable
internal fun DatePickerCalendar(
    state:       DatePickerState,
    title:       String,
    lang:        AppLanguage,
    today:       String,
    formatter:   DatePickerFormatter,
    locale:      CalendarLocale,
    onDayChosen: (Long) -> Unit,
    modifier:    Modifier = Modifier,
    headline:    @Composable () -> Unit
) {
    val colors = DatePickerDefaults.colors()
    val shown = PickerMonth.ofMillis(state.displayedMonthMillis)
    val toPrev = { state.showMonth(PickerMonth.ofIndex(shown.index - 1)) }
    val toNext = { state.showMonth(PickerMonth.ofIndex(shown.index + 1)) }
    val currentToPrev by rememberUpdatedState(toPrev)
    val currentToNext by rememberUpdatedState(toNext)
    Column(modifier.verticalScroll(rememberScrollState())) {
        CompositionLocalProvider(LocalAppLanguage provides lang) {
            Text(
                text     = title,
                modifier = Modifier
                    .padding(start = Spacing.xl, end = Spacing.md, top = Spacing.lg)
                    .semantics { heading() },
                style    = MaterialTheme.typography.labelLarge,
                color    = colors.titleContentColor
            )
            Row(
                modifier          = Modifier.fillMaxWidth().padding(end = Spacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f)) {
                    CompositionLocalProvider(LocalContentColor provides colors.headlineContentColor) { headline() }
                }
                IconButton(onClick = { state.displayMode = DisplayMode.Input }) {
                    Icon(AppIcons.Edit, contentDescription = AppStrings.get("datepicker.switch_to_input", lang))
                }
            }
            HorizontalDivider(color = colors.dividerColor)
            Column(Modifier.padding(horizontal = Spacing.md)) {
                MonthNavigationHeader(
                    year            = shown.year,
                    month           = shown.month,
                    monthLabel      = DateUtils.formatMonthLabel(shown.year, shown.month, lang),
                    onPrev          = toPrev,
                    onNext          = toNext,
                    onMonthSelected = { year, month -> state.showMonth(PickerMonth(year.coerceIn(state.yearRange), month)) }
                )
                WeekdayRow(lang, colors)
                MonthDays(
                    shown       = shown,
                    state       = state,
                    today       = today,
                    formatter   = formatter,
                    locale      = locale,
                    colors      = colors,
                    onDayChosen = onDayChosen,
                    modifier    = Modifier
                        .testTag(DATE_PICKER_MONTH_GRID_TAG)
                        .monthSwipe(onPrev = { currentToPrev() }, onNext = { currentToNext() })
                )
            }
        }
    }
}

@Composable
private fun WeekdayRow(lang: AppLanguage, colors: DatePickerColors) {
    val names = weekdayNames(lang)
    Row(
        modifier          = Modifier.fillMaxWidth().heightIn(min = WEEKDAY_ROW_HEIGHT).testTag(DATE_PICKER_WEEKDAY_ROW_TAG),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppStrings.weekdays(lang).forEachIndexed { index, letter ->
            Text(
                text      = letter,
                modifier  = Modifier.weight(1f).semantics { contentDescription = names[index] },
                style     = MaterialTheme.typography.bodyLarge,
                color     = colors.weekdayContentColor,
                textAlign = TextAlign.Center,
                maxLines  = 1
            )
        }
    }
}

@Composable
private fun MonthDays(
    shown:       PickerMonth,
    state:       DatePickerState,
    today:       String,
    formatter:   DatePickerFormatter,
    locale:      CalendarLocale,
    colors:      DatePickerColors,
    onDayChosen: (Long) -> Unit,
    modifier:    Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val firstDay = LocalDate(shown.year, shown.month, 1)
    val startMillis = DateUtils.isoToUtcMillis(firstDay.toString()) ?: return
    val leading = firstDay.dayOfWeek.isoDayNumber - 1
    val dayCount = YearMonth(shown.year, shown.month).numberOfDays
    val todayLabel = AppStrings.get("forecast.day.today", lang)
    val pickableYear = shown.year in state.yearRange
    Column(modifier) {
        repeat(CALENDAR_ROWS) { row ->
            Row(Modifier.fillMaxWidth()) {
                repeat(DAYS_PER_WEEK) { column ->
                    val day = row * DAYS_PER_WEEK + column - leading + 1
                    if (day in 1..dayCount) {
                        val millis = startMillis + (day - 1) * DAY_MILLIS
                        val isToday = DateUtils.utcMillisToIso(millis) == today
                        val date = formatter.formatDate(millis, locale, forContentDescription = true).orEmpty()
                        PickerDay(
                            day         = day,
                            selected    = state.selectedDateMillis == millis,
                            isToday     = isToday,
                            enabled     = pickableYear && state.selectableDates.isSelectableDate(millis),
                            description = if (isToday) "$date, $todayLabel" else date,
                            colors      = colors,
                            onClick     = { onDayChosen(millis) }
                        )
                    } else {
                        Spacer(Modifier.weight(1f).height(DAY_CELL_HEIGHT))
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.PickerDay(
    day:         Int,
    selected:    Boolean,
    isToday:     Boolean,
    enabled:     Boolean,
    description: String,
    colors:      DatePickerColors,
    onClick:     () -> Unit
) {
    val interactions = remember { MutableInteractionSource() }
    val shape = MaterialTheme.shapes.small
    val textColor = when {
        selected && enabled -> colors.selectedDayContentColor
        selected            -> colors.disabledSelectedDayContentColor
        !enabled            -> colors.disabledDayContentColor
        isToday             -> colors.todayContentColor
        else                -> colors.dayContentColor
    }
    Box(
        modifier         = Modifier
            .weight(1f)
            .height(DAY_CELL_HEIGHT)
            .selectable(
                selected          = selected,
                interactionSource = interactions,
                indication        = null,
                enabled           = enabled,
                role              = Role.Button,
                onClick           = onClick
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier         = Modifier
                .size(DAY_MARK_SIZE)
                .clip(shape)
                .then(
                    if (selected) {
                        Modifier.background(
                            if (enabled) colors.selectedDayContainerColor else colors.disabledSelectedDayContainerColor,
                            shape
                        )
                    } else {
                        Modifier
                    }
                )
                .then(if (isToday && !selected) Modifier.border(TODAY_OUTLINE_WIDTH, colors.todayDateBorderColor, shape) else Modifier)
                .indication(interactions, LocalIndication.current),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text     = day.toString(),
                modifier = Modifier.clearAndSetSemantics { },
                style    = MaterialTheme.typography.bodyLarge,
                color    = textColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
internal fun DatePickerHeadline(text: String, isError: Boolean, modifier: Modifier = Modifier) {
    Text(
        text     = text,
        modifier = modifier
            .padding(start = Spacing.xl, bottom = Spacing.md)
            .then(if (isError) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
        style    = MaterialTheme.typography.headlineLarge,
        color    = if (isError) MaterialTheme.colorScheme.error else LocalContentColor.current
    )
}

internal fun weekdayNames(lang: AppLanguage): List<String> =
    if (lang == AppLanguage.EN) {
        listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
    } else {
        listOf("esmaspäev", "teisipäev", "kolmapäev", "neljapäev", "reede", "laupäev", "pühapäev")
    }
