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
import android.content.res.Configuration
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar
import java.util.Locale

private val ESTONIAN_MONTHS_FULL = listOf(
    "jaanuar", "veebruar", "märts", "aprill", "mai", "juuni",
    "juuli", "august", "september", "oktoober", "november", "detsember"
)

private val ENGLISH_MONTHS_FULL = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December"
)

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
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val minSelectableMillis = remember(minSelectableIso) { minSelectableIso?.let(::isoToUtcMillis) }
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

    val formatter = remember(lang) {
        if (lang == AppLanguage.EN) {
            object : DatePickerFormatter {
                override fun formatMonthYear(monthMillis: Long?, locale: Locale): String? {
                    if (monthMillis == null) return null
                    val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).also { it.timeInMillis = monthMillis }
                    val mn = ENGLISH_MONTHS_FULL[cal.get(Calendar.MONTH)]
                    return "$mn ${cal.get(Calendar.YEAR)}"
                }
                override fun formatDate(dateMillis: Long?, locale: Locale, forContentDescription: Boolean): String? {
                    if (dateMillis == null) return null
                    val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).also { it.timeInMillis = dateMillis }
                    val mn = ENGLISH_MONTHS_FULL[cal.get(Calendar.MONTH)]
                    return "${mn} ${cal.get(Calendar.DATE)}, ${cal.get(Calendar.YEAR)}"
                }
            }
        } else {
            object : DatePickerFormatter {
                override fun formatMonthYear(monthMillis: Long?, locale: Locale): String? {
                    if (monthMillis == null) return null
                    val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).also { it.timeInMillis = monthMillis }
                    val mn = ESTONIAN_MONTHS_FULL[cal.get(Calendar.MONTH)]
                    return "$mn ${cal.get(Calendar.YEAR)}"
                }
                override fun formatDate(dateMillis: Long?, locale: Locale, forContentDescription: Boolean): String? {
                    if (dateMillis == null) return null
                    val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).also { it.timeInMillis = dateMillis }
                    val mn = ESTONIAN_MONTHS_FULL[cal.get(Calendar.MONTH)]
                    return "${cal.get(Calendar.DATE)}. $mn ${cal.get(Calendar.YEAR)}"
                }
            }
        }
    }
    val pickerLocale = if (lang == AppLanguage.EN) Locale.ENGLISH else Locale("et", "EE")
    val currentConfig = LocalConfiguration.current
    val localizedConfig = remember(currentConfig, lang) {
        Configuration(currentConfig).also { it.setLocale(pickerLocale) }
    }
    val context = LocalContext.current
    val localizedContext = remember(context, pickerLocale) {
        val config = android.content.res.Configuration(context.resources.configuration).also {
            it.setLocale(pickerLocale)
        }
        context.createConfigurationContext(config)
    }

    remember(pickerLocale) {
        Locale.setDefault(pickerLocale)
        true
    }

    val datePickerState = rememberSaveable(
        lang, isLandscape, minSelectableIso, initialIso,
        saver = Saver(
            save    = { state -> state.selectedDateMillis ?: Long.MIN_VALUE },
            restore = { millis: Long ->
                val restoredMillis = millis.takeIf { it != Long.MIN_VALUE }
                val selectedMillis = coerceToSelectableDate(restoredMillis)
                Locale.setDefault(pickerLocale)
                DatePickerState(
                    locale                    = pickerLocale,
                    initialSelectedDateMillis = selectedMillis,
                    initialDisplayMode        = if (isLandscape) DisplayMode.Input else DisplayMode.Picker,
                    selectableDates           = selectableDates
                )
            }
        )
    ) {
        DatePickerState(
            locale                    = pickerLocale,
            initialSelectedDateMillis = coerceToSelectableDate(isoToUtcMillis(initialIso)),
            initialDisplayMode        = if (isLandscape) DisplayMode.Input else DisplayMode.Picker,
            selectableDates           = selectableDates
        )
    }
    val selectedMillis = datePickerState.selectedDateMillis
    val canConfirmSelection = selectedMillis != null &&
        (minSelectableMillis == null || selectedMillis >= minSelectableMillis)
    CompositionLocalProvider(
        LocalConfiguration provides localizedConfig,
        LocalContext provides localizedContext
    ) {
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton    = {
                TextButton(
                    enabled = canConfirmSelection,
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            if (minSelectableMillis == null || millis >= minSelectableMillis) {
                                onConfirm(utcMillisToIso(millis))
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
                    val dateText = if (datePickerState.selectedDateMillis != null) {
                        formatter.formatDate(
                            datePickerState.selectedDateMillis,
                            locale = pickerLocale,
                            forContentDescription = false
                        )
                    } else {
                        if (datePickerState.displayMode == DisplayMode.Input) {
                            AppStrings.get("datepicker.enter_date", lang)
                        } else {
                            AppStrings.get("datepicker.selected_date", lang)
                        }
                    }
                    Text(
                        text     = dateText ?: "",
                        modifier = Modifier.padding(start = 24.dp, bottom = 12.dp),
                        style    = MaterialTheme.typography.headlineLarge
                    )
                },
                showModeToggle   = true,
                dateFormatter    = formatter
            )
        }
    }
}

fun isoToShortDisplay(iso: String): String {
    val parts = iso.split("-")
    return if (parts.size == 3) "${parts[2]}.${parts[1]}" else iso
}

fun isoToUtcMillis(iso: String): Long? {
    val parts = iso.split("-")
    if (parts.size != 3) return null
    val year  = parts[0].toIntOrNull() ?: return null
    val month = parts[1].toIntOrNull() ?: return null
    val day   = parts[2].toIntOrNull() ?: return null
    return Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
        set(year, month - 1, day, 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

fun utcMillisToIso(millis: Long): String {
    val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
    cal.timeInMillis = millis
    return "%04d-%02d-%02d".format(
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH)
    )
}

private val ESTONIAN_MONTHS_SHORT = listOf(
    "jaan", "veeb", "mär", "apr", "mai", "juun",
    "juul", "aug", "sept", "okt", "nov", "dets"
)

private val ENGLISH_MONTHS_SHORT = listOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
)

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
            Button(onClick = { onConfirm(selectedYear, selectedMonth) }) { Text("OK") }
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
                .clickable { showPicker = true }
        )
        IconButton(onClick = onNext) {
            Icon(Icons.Default.ChevronRight, contentDescription = AppStrings.get("calendar.next_month", lang))
        }
    }
}
