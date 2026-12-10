package ee.nano.ui.common

import ee.nano.ui.theme.AppIcons
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CalendarLocale
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerFormatter
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.DatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import ee.nano.util.DateUtils
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import ee.nano.ui.theme.Spacing

private val ESTONIAN_MONTHS_FULL = DateUtils.ESTONIAN_MONTHS_FULL
private val ENGLISH_MONTHS_FULL = DateUtils.ENGLISH_MONTHS_FULL

internal val ENGLISH_PICKER_LOCALE: CalendarLocale = calendarLocale("en-GB")
internal val ESTONIAN_PICKER_LOCALE: CalendarLocale = calendarLocale("et-EE")

internal fun datePickerLocale(lang: AppLanguage): CalendarLocale = when (lang) {
    AppLanguage.EN -> ENGLISH_PICKER_LOCALE
    AppLanguage.ET -> ESTONIAN_PICKER_LOCALE
}

internal fun pickerOpeningMonthMillis(selected: Long?, today: String): Long? =
    selected ?: DateUtils.isoToUtcMillis(today)

@Composable
fun DateInputDialog(
    title:      String,
    initialIso: String,
    lang:       AppLanguage = AppLanguage.ET,
    bounds:     PickerBounds = PickerBounds(),
    onConfirm:  (String) -> Unit,
    onDismiss:  () -> Unit
) {
    val compactHeight = rememberIsCompactHeight()
    val formatter = remember(lang) { datePickerFormatter(lang) }
    val pickerLocale = datePickerLocale(lang)
    val selectableDates = remember { BoundedSelectableDates(bounds) }
    val clock = LocalAppClock.current
    val openingFallbackDay = remember { bounds.openingDay(DateUtils.today(clock)) }

    remember(pickerLocale) { PickerLocaleHold(pickerLocale) }

    val datePickerState = rememberSaveable(
        lang, initialIso,
        saver = Saver(
            save    = { state -> state.selectedDateMillis ?: Long.MIN_VALUE },
            restore = { millis: Long ->
                val selected = millis.takeIf { it != Long.MIN_VALUE }
                DatePickerState(
                    locale                      = pickerLocale,
                    initialSelectedDateMillis   = selected,
                    initialDisplayedMonthMillis = pickerOpeningMonthMillis(selected, openingFallbackDay),
                    initialDisplayMode          = if (compactHeight) DisplayMode.Input else DisplayMode.Picker,
                    selectableDates             = selectableDates
                )
            }
        )
    ) {
        val selected = DateUtils.isoToUtcMillis(initialIso)
        DatePickerState(
            locale                      = pickerLocale,
            initialSelectedDateMillis   = selected,
            initialDisplayedMonthMillis = pickerOpeningMonthMillis(selected, openingFallbackDay),
            initialDisplayMode          = if (compactHeight) DisplayMode.Input else DisplayMode.Picker,
            selectableDates             = selectableDates
        )
    }
    LaunchedEffect(compactHeight) {
        if (compactHeight) datePickerState.displayMode = DisplayMode.Input
    }
    fun rejectsTypedDate(digits: String?): Boolean {
        if (datePickerState.displayMode != DisplayMode.Input || digits == null || !isImpossibleTypedDate(digits)) {
            return false
        }
        val month = YearMonth(digits.substring(4).toInt(), digits.substring(2, 4).toInt())
        return month.year in datePickerState.yearRange
    }

    val typedDigits = rememberTypedDateDigits(inputMode = datePickerState.displayMode == DisplayMode.Input) { digits ->
        if (rejectsTypedDate(digits)) datePickerState.selectedDateMillis = null
    }

    val impossibleTypedDate = rejectsTypedDate(typedDigits.value)
    LaunchedEffect(impossibleTypedDate, datePickerState.selectedDateMillis) {
        if (impossibleTypedDate) datePickerState.selectedDateMillis = null
    }

    val currentOnConfirm by rememberUpdatedState(onConfirm)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val dayTapAppliesState = remember(datePickerState) {
        DayTapAppliesState(datePickerState) { millis ->
            currentOnConfirm(DateUtils.utcMillisToIso(millis))
            currentOnDismiss()
        }
    }

    val selectedMillis = datePickerState.selectedDateMillis
    val canConfirmSelection = selectedMillis != null && !impossibleTypedDate
    DatePickerFrame(
        paneTitle        = title,
        locale           = pickerLocale,
        onDismissRequest = onDismiss,
        confirmButton    = {
            if (datePickerState.displayMode == DisplayMode.Input) {
                TextButton(
                    enabled = canConfirmSelection,
                    onClick = {
                        if (rejectsTypedDate(typedDigits.value)) return@TextButton
                        datePickerState.selectedDateMillis?.let { millis -> onConfirm(DateUtils.utcMillisToIso(millis)) }
                        onDismiss()
                    },
                    shape = MaterialTheme.shapes.small
                ) { Text(AppStrings.get("datepicker.ok", lang)) }
            }
        },
        dismissButton    = {
            TextButton(onClick = onDismiss, shape = MaterialTheme.shapes.small) { Text(AppStrings.get("datepicker.cancel", lang)) }
        }
    ) {
        MaterialTheme(typography = datePickerTypography(MaterialTheme.typography, datePickerState.displayMode)) {
            DatePicker(
                state          = dayTapAppliesState,
                focusRequester = null,
                title          = {
                    Text(
                        text     = title,
                        modifier = Modifier.padding(start = Spacing.xl, top = Spacing.lg),
                        style    = MaterialTheme.typography.labelLarge
                    )
                },
                headline       = {
                    if (impossibleTypedDate) {
                        Text(
                            text     = AppStrings.get("datepicker.no_such_date", lang),
                            modifier = Modifier
                                .padding(start = Spacing.xl, bottom = Spacing.md)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                            style    = MaterialTheme.typography.headlineLarge,
                            color    = MaterialTheme.colorScheme.error
                        )
                    } else {
                        val dateText = if (datePickerState.selectedDateMillis != null) {
                            formatter.formatDate(
                                datePickerState.selectedDateMillis,
                                locale = pickerLocale,
                                forContentDescription = false
                            )
                        } else if (datePickerState.displayMode == DisplayMode.Input) {
                            AppStrings.get("datepicker.enter_date", lang)
                        } else {
                            AppStrings.get("datepicker.selected_date", lang)
                        }
                        Text(
                            text     = dateText ?: "",
                            modifier = Modifier.padding(start = Spacing.xl, bottom = Spacing.md),
                            style    = MaterialTheme.typography.headlineLarge
                        )
                    }
                },
                showModeToggle   = true,
                dateFormatter    = formatter
            )
        }
    }
}

internal const val SMALL_CAPITALS_FEATURE = "smcp"

internal fun datePickerTypography(typography: Typography, displayMode: DisplayMode): Typography =
    if (displayMode == DisplayMode.Picker) {
        typography.copy(bodyLarge = typography.bodyLarge.copy(fontFeatureSettings = SMALL_CAPITALS_FEATURE))
    } else {
        typography
    }

private class DayTapAppliesState(
    private val state: DatePickerState,
    private val onDayChosen: (Long) -> Unit
) : DatePickerState by state {
    override var selectedDateMillis: Long?
        get() = state.selectedDateMillis
        set(value) {
            state.selectedDateMillis = value
            val chosen = state.selectedDateMillis
            if (state.displayMode == DisplayMode.Picker && value != null && chosen != null) onDayChosen(chosen)
        }
}

internal fun datePickerFormatter(lang: AppLanguage): DatePickerFormatter {
    val months = if (lang == AppLanguage.EN) ENGLISH_MONTHS_FULL else ESTONIAN_MONTHS_FULL
    val dayDot = if (lang == AppLanguage.EN) "" else "."
    return object : DatePickerFormatter {
        override fun formatMonthYear(monthMillis: Long?, locale: CalendarLocale): String? {
            if (monthMillis == null) return null
            val date = LocalDate.parse(DateUtils.utcMillisToIso(monthMillis))
            return "${DateUtils.capitalizedMonthName(months[date.month.number - 1])} ${date.year}"
        }
        override fun formatDate(dateMillis: Long?, locale: CalendarLocale, forContentDescription: Boolean): String? {
            if (dateMillis == null) return null
            val date = LocalDate.parse(DateUtils.utcMillisToIso(dateMillis))
            val text = "${date.day}$dayDot ${months[date.month.number - 1]} ${date.year}"
            val weekdays = if (lang == AppLanguage.EN) {
                listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
            } else {
                listOf("esmaspäev", "teisipäev", "kolmapäev", "neljapäev", "reede", "laupäev", "pühapäev")
            }
            return if (forContentDescription) "${weekdays[date.dayOfWeek.isoDayNumber - 1]}, $text" else text
        }
    }
}

fun isoToShortDisplay(iso: String): String = DateUtils.isoToShortDisplay(iso)

fun isoToUtcMillis(iso: String): Long? = DateUtils.isoToUtcMillis(iso)

fun utcMillisToIso(millis: Long): String = DateUtils.utcMillisToIso(millis)

private val ESTONIAN_MONTHS_SHORT = DateUtils.ESTONIAN_MONTHS_SHORT
private val ENGLISH_MONTHS_SHORT = DateUtils.ENGLISH_MONTHS_SHORT

@Composable
fun MonthYearPickerDialog(
    initialYear:  Int,
    initialMonth: Int,
    onConfirm:    (year: Int, month: Int) -> Unit,
    onDismiss:    () -> Unit
) {
    val lang = LocalAppLanguage.current
    val monthNames = (if (lang == AppLanguage.EN) ENGLISH_MONTHS_SHORT else ESTONIAN_MONTHS_SHORT)
        .map(DateUtils::capitalizedMonthName)

    var selectedYear  by rememberSaveable { mutableStateOf(initialYear) }
    var selectedMonth by rememberSaveable { mutableStateOf(initialMonth.coerceIn(1, 12)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = null,
        text  = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = { selectedYear-- }) {
                        Icon(AppIcons.ChevronLeft, contentDescription = AppStrings.get("calendar.prev_year", lang))
                    }
                    Text(
                        text       = selectedYear.toString(),
                        style      = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign  = TextAlign.Center
                    )
                    IconButton(onClick = { selectedYear++ }) {
                        Icon(AppIcons.ChevronRight, contentDescription = AppStrings.get("calendar.next_year", lang))
                    }
                }

                monthNames.chunked(4).forEachIndexed { rowIdx, row ->
                    Row(
                        modifier              = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
                    ) {
                        row.forEachIndexed { colIdx, name ->
                            val monthNum  = rowIdx * 4 + colIdx + 1
                            val isSelected = monthNum == selectedMonth
                            FilterChip(
                                selected = isSelected,
                                border = outlinedFilterChipBorder(selected = isSelected),
                                onClick  = { selectedMonth = monthNum },
                                label    = {
                                    Text(
                                        text      = name,
                                        style     = MaterialTheme.typography.labelSmall,
                                        textAlign = TextAlign.Center
                                    )
                                },
                                colors   = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selectedYear, selectedMonth) }, shape = MaterialTheme.shapes.small) { Text(AppStrings.get("datepicker.ok", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = MaterialTheme.shapes.small) { Text(AppStrings.get("action.cancel", lang)) }
        }
    )
}

@Composable
fun MonthNavigationHeader(
    year:             Int,
    month:            Int,
    monthLabel:       String,
    onPrev:           () -> Unit,
    onNext:           () -> Unit,
    modifier:         Modifier = Modifier,
    onMonthSelected:  (year: Int, month: Int) -> Unit
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }

    if (showPicker) {
        MonthYearPickerDialog(
            initialYear  = year,
            initialMonth = month,
            onConfirm    = { y, m ->
                onMonthSelected(y, m)
                showPicker = false
            },
            onDismiss    = { showPicker = false }
        )
    }

    Row(
        modifier              = modifier.fillMaxWidth(),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        val lang = LocalAppLanguage.current
        IconButton(onClick = onPrev) {
            Icon(AppIcons.ChevronLeft, contentDescription = AppStrings.get("calendar.prev_month", lang))
        }
        Text(
            text       = monthLabel,
            style      = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign  = TextAlign.Center,
            modifier   = Modifier
                .weight(1f)
                .clickable(
                    role         = Role.Button,
                    onClickLabel = AppStrings.get("calendar.choose_month", lang)
                ) { showPicker = true }
        )
        IconButton(onClick = onNext) {
            Icon(AppIcons.ChevronRight, contentDescription = AppStrings.get("calendar.next_month", lang))
        }
    }
}
