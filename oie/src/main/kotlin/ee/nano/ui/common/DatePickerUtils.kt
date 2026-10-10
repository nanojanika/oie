package ee.nano.ui.common

import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.RememberObserver
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerFormatter
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.util.DateUtils
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale

private val ESTONIAN_MONTHS_FULL = DateUtils.ESTONIAN_MONTHS_FULL
private val ENGLISH_MONTHS_FULL = DateUtils.ENGLISH_MONTHS_FULL

internal val ENGLISH_PICKER_LOCALE: Locale = Locale.UK
internal val ESTONIAN_PICKER_LOCALE: Locale = Locale.forLanguageTag("et-EE")

internal fun datePickerLocale(lang: AppLanguage): Locale = when (lang) {
    AppLanguage.EN -> ENGLISH_PICKER_LOCALE
    AppLanguage.ET -> ESTONIAN_PICKER_LOCALE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateInputDialog(
    title:      String,
    initialIso: String,
    lang:       AppLanguage = AppLanguage.ET,
    minSelectableIso: String? = null,
    onConfirm:  (String) -> Unit,
    onDismiss:  () -> Unit
) {
    val compactHeight = rememberIsCompactHeight()
    val minSelectableMillis = remember(minSelectableIso) { minSelectableIso?.let { DateUtils.isoToUtcMillis(it) } }
    val minSelectableYear = remember(minSelectableIso) { minSelectableIso?.take(4)?.toIntOrNull() }
    val selectableDates = remember(minSelectableMillis, minSelectableYear) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                minSelectableMillis?.let { utcTimeMillis >= it } ?: true

            override fun isSelectableYear(year: Int): Boolean =
                minSelectableYear?.let { year >= it } ?: true
        }
    }

    fun coerceToSelectableDate(millis: Long?): Long? =
        if (millis != null && minSelectableMillis != null && millis < minSelectableMillis) {
            minSelectableMillis
        } else {
            millis
        }

    val formatter = remember(lang) { datePickerFormatter(lang) }
    val pickerLocale = datePickerLocale(lang)

    remember(pickerLocale) { PickerDefaultLocale.Hold(pickerLocale) }

    val datePickerState = rememberSaveable(
        lang, minSelectableIso, initialIso,
        saver = Saver(
            save    = { state -> state.selectedDateMillis ?: Long.MIN_VALUE },
            restore = { millis: Long ->
                val restoredMillis = millis.takeIf { it != Long.MIN_VALUE }
                val selectedMillis = coerceToSelectableDate(restoredMillis)
                DatePickerState(
                    locale                    = pickerLocale,
                    initialSelectedDateMillis = selectedMillis,
                    initialDisplayMode        = if (compactHeight) DisplayMode.Input else DisplayMode.Picker,
                    selectableDates           = selectableDates
                )
            }
        )
    ) {
        DatePickerState(
            locale                    = pickerLocale,
            initialSelectedDateMillis = coerceToSelectableDate(DateUtils.isoToUtcMillis(initialIso)),
            initialDisplayMode        = if (compactHeight) DisplayMode.Input else DisplayMode.Picker,
            selectableDates           = selectableDates
        )
    }
    LaunchedEffect(compactHeight) {
        if (compactHeight) datePickerState.displayMode = DisplayMode.Input
    }
    val typedDigits = rememberTypedDateDigits(inputMode = datePickerState.displayMode == DisplayMode.Input)

    fun rejectsTypedDate(digits: String?): Boolean {
        if (datePickerState.displayMode != DisplayMode.Input || digits == null || !isImpossibleTypedDate(digits)) {
            return false
        }
        val monthEnd = YearMonth.of(digits.substring(4).toInt(), digits.substring(2, 4).toInt()).atEndOfMonth()
        val monthEndMillis = monthEnd.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        return monthEnd.year in datePickerState.yearRange &&
            (minSelectableMillis == null || monthEndMillis >= minSelectableMillis)
    }

    val impossibleTypedDate = rejectsTypedDate(typedDigits.value)
    LaunchedEffect(impossibleTypedDate, datePickerState.selectedDateMillis) {
        if (impossibleTypedDate) datePickerState.selectedDateMillis = null
    }

    val selectedMillis = datePickerState.selectedDateMillis
    val canConfirmSelection = selectedMillis != null && !impossibleTypedDate &&
        (minSelectableMillis == null || selectedMillis >= minSelectableMillis)
    DatePickerFrame(
        paneTitle        = title,
        locale           = pickerLocale,
        onDismissRequest = onDismiss,
        confirmButton    = {
            TextButton(
                enabled = canConfirmSelection,
                onClick = {
                    if (rejectsTypedDate(typedDigits.value)) return@TextButton
                    datePickerState.selectedDateMillis?.let { millis ->
                        if (minSelectableMillis == null || millis >= minSelectableMillis) {
                            onConfirm(DateUtils.utcMillisToIso(millis))
                        }
                    }
                    onDismiss()
                }
            ) { Text(AppStrings.get("datepicker.ok", lang)) }
        },
        dismissButton    = {
            TextButton(onClick = onDismiss) { Text(AppStrings.get("datepicker.cancel", lang)) }
        }
    ) {
        DatePicker(
            state          = datePickerState,
            title          = {
                Text(
                    text     = title,
                    modifier = Modifier.padding(start = 24.dp, top = 16.dp),
                    style    = MaterialTheme.typography.labelLarge
                )
            },
            headline       = {
                if (impossibleTypedDate) {
                    Text(
                        text     = AppStrings.get("datepicker.no_such_date", lang),
                        modifier = Modifier
                            .padding(start = 24.dp, bottom = 12.dp)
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
                        modifier = Modifier.padding(start = 24.dp, bottom = 12.dp),
                        style    = MaterialTheme.typography.headlineLarge
                    )
                }
            },
            showModeToggle   = true,
            dateFormatter    = formatter
        )
    }
}

internal object PickerDefaultLocale {
    private val lock = Any()
    private var holds = 0
    private var saved: Locale? = null
    private var applied: Locale? = null

    fun acquire(locale: Locale) = synchronized(lock) {
        if (holds == 0) saved = Locale.getDefault()
        holds++
        applied = locale
        Locale.setDefault(locale)
    }

    fun release() = synchronized(lock) {
        if (holds == 0) return@synchronized
        holds--
        if (holds == 0) {
            val previous = saved
            if (previous != null && Locale.getDefault() == applied) Locale.setDefault(previous)
            saved = null
            applied = null
        }
    }

    class Hold(locale: Locale) : RememberObserver {
        private var released = false

        init { acquire(locale) }

        private fun end() {
            if (!released) { released = true; release() }
        }

        override fun onRemembered() = Unit
        override fun onForgotten() = end()
        override fun onAbandoned() = end()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
internal fun datePickerFormatter(lang: AppLanguage): DatePickerFormatter {
    val months = if (lang == AppLanguage.EN) ENGLISH_MONTHS_FULL else ESTONIAN_MONTHS_FULL
    val dayDot = if (lang == AppLanguage.EN) "" else "."
    return object : DatePickerFormatter {
        override fun formatMonthYear(monthMillis: Long?, locale: Locale): String? {
            if (monthMillis == null) return null
            val date = Instant.ofEpochMilli(monthMillis).atZone(ZoneOffset.UTC)
            return "${months[date.monthValue - 1]} ${date.year}"
        }
        override fun formatDate(dateMillis: Long?, locale: Locale, forContentDescription: Boolean): String? {
            if (dateMillis == null) return null
            val date = Instant.ofEpochMilli(dateMillis).atZone(ZoneOffset.UTC)
            val text = "${date.dayOfMonth}$dayDot ${months[date.monthValue - 1]} ${date.year}"
            return if (forContentDescription) "${date.dayOfWeek.getDisplayName(TextStyle.FULL, datePickerLocale(lang))}, $text" else text
        }
    }
}

fun isoToShortDisplay(iso: String): String = DateUtils.isoToShortDisplay(iso)

fun isoToUtcMillis(iso: String): Long? = DateUtils.isoToUtcMillis(iso)

fun utcMillisToIso(millis: Long): String = DateUtils.utcMillisToIso(millis)

private val ESTONIAN_MONTHS_SHORT = DateUtils.ESTONIAN_MONTHS_SHORT
private val ENGLISH_MONTHS_SHORT = DateUtils.ENGLISH_MONTHS_SHORT

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthYearPickerDialog(
    initialYear:  Int,
    initialMonth: Int,
    onConfirm:    (year: Int, month: Int) -> Unit,
    onDismiss:    () -> Unit
) {
    val lang = LocalAppLanguage.current
    val monthNames = if (lang == AppLanguage.EN) ENGLISH_MONTHS_SHORT else ESTONIAN_MONTHS_SHORT

    var selectedYear  by rememberSaveable { mutableStateOf(initialYear) }
    var selectedMonth by rememberSaveable { mutableStateOf(initialMonth.coerceIn(1, 12)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = null,
        text  = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = { selectedYear-- }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = AppStrings.get("calendar.prev_year", lang))
                    }
                    Text(
                        text       = selectedYear.toString(),
                        style      = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign  = TextAlign.Center
                    )
                    IconButton(onClick = { selectedYear++ }) {
                        Icon(Icons.Default.ChevronRight, contentDescription = AppStrings.get("calendar.next_year", lang))
                    }
                }

                monthNames.chunked(4).forEachIndexed { rowIdx, row ->
                    Row(
                        modifier              = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        row.forEachIndexed { colIdx, name ->
                            val monthNum  = rowIdx * 4 + colIdx + 1
                            val isSelected = monthNum == selectedMonth
                            FilterChip(
                                selected = isSelected,
                                onClick  = { selectedMonth = monthNum },
                                label    = {
                                    Text(
                                        text      = name,
                                        style     = MaterialTheme.typography.labelSmall,
                                        fontSize  = 11.sp,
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
            Button(onClick = { onConfirm(selectedYear, selectedMonth) }) { Text(AppStrings.get("datepicker.ok", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(AppStrings.get("action.cancel", lang)) }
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
        modifier              = Modifier.fillMaxWidth(),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        val lang = LocalAppLanguage.current
        IconButton(onClick = onPrev) {
            Icon(Icons.Default.ChevronLeft, contentDescription = AppStrings.get("calendar.prev_month", lang))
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
            Icon(Icons.Default.ChevronRight, contentDescription = AppStrings.get("calendar.next_month", lang))
        }
    }
}
