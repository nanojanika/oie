package ee.nano.ui.diary

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.SymptomMark
import ee.nano.ui.common.MonthNavigationHeader
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.theme.MedicationBlue
import ee.nano.ui.theme.MedicationStripAlpha
import ee.nano.ui.theme.SeverityHigh
import ee.nano.ui.theme.SymptomMarkColor
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

private object SymptomCalendarDefaults {
    const val NOTE_MAX_LENGTH = 120
    const val NOTE_MAX_LINES = 3
    val LOADING_BOX_HEIGHT = 300.dp
    
    const val RATIO_TABLET_LANDSCAPE = 1.4f
    const val RATIO_TABLET_PORTRAIT = 1.0f
    const val RATIO_PHONE_LANDSCAPE = 1.8f
    const val RATIO_PHONE_PORTRAIT = 0.85f
    
    val X_MARK_SIZE_LANDSCAPE = 11.dp
    val X_MARK_SIZE_PORTRAIT = 14.dp
    val X_MARK_SIZE_LEGEND = 10.dp
    val OIE_DOT_SIZE = 5.dp
    val LEGEND_ICON_SIZE = 18.dp
    val OIE_LEGEND_DOT_SIZE = 8.dp
    val MED_STRIP_WIDTH = 3.dp
    val MED_STRIP_HEIGHT = 12.dp
    
    val CELL_PADDING_LANDSCAPE = 1.dp
    val CELL_PADDING_PORTRAIT = 2.dp
    val TODAY_BORDER_WIDTH = 1.5.dp
    val SCREEN_PADDING = 16.dp
    val SCREEN_PADDING_LANDSCAPE = 8.dp
    val SPACING_COMPACT = 4.dp
    val SPACING_NORMAL = 8.dp
    val SPACING_WIDE = 16.dp
    
    const val ALPHA_MUTED = 0.50f
    const val ALPHA_SECONDARY = 0.60f
    const val ALPHA_HINT = 0.65f
    const val ALPHA_INFO = 0.75f
    const val ALPHA_BACKGROUND = 0.15f
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SymptomMarkCalendar(
    state: CalendarSectionState,
    actions: CalendarSectionActions,
    monitoredSymptomLabel:  String? = null
) {
    val lang = LocalAppLanguage.current

    val markedDates: Set<String> = when {
        state.activeTargetUid != null -> state.activeRemoteDiaryDates
        state.showOwnData            -> state.localMarkedDates + state.remoteOwnSymptomDates
        else                         -> emptySet()
    }

    var noteDialogDate              by remember { mutableStateOf<String?>(null) }
    var noteDialogText              by remember { mutableStateOf("") }
    var noteDialogExistingLocalMark by remember { mutableStateOf<SymptomMark?>(null) }
    var noteDialogExistingRemoteMark by remember { mutableStateOf<SymptomMark?>(null) }
    var noteDialogIsChildContext    by remember { mutableStateOf(false) }

    fun resetNoteDialog() {
        noteDialogDate               = null
        noteDialogText               = ""
        noteDialogExistingLocalMark  = null
        noteDialogExistingRemoteMark = null
        noteDialogIsChildContext     = false
    }

    noteDialogDate?.let { date ->
        val isEditing = noteDialogExistingLocalMark != null || noteDialogExistingRemoteMark != null
        AlertDialog(
            onDismissRequest = { resetNoteDialog() },
            title  = { Text(if (isEditing) AppStrings.get("symmark.edit", lang) else AppStrings.get("calendar.symptom_day", lang)) },
            text   = {
                Column(verticalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_NORMAL)) {
                    Text(
                        text  = if (isEditing) "${AppStrings.get("symmark.edit", lang)}:" else "${AppStrings.get("entry.notes_placeholder", lang)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_HINT)
                    )
                    OutlinedTextField(
                        value         = noteDialogText,
                        onValueChange = { noteDialogText = it.take(SymptomCalendarDefaults.NOTE_MAX_LENGTH) },
                        placeholder   = { Text(AppStrings.get("entry.notes_placeholder", lang)) },
                        singleLine    = false,
                        maxLines      = SymptomCalendarDefaults.NOTE_MAX_LINES,
                        modifier      = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val note = noteDialogText.trim()
                    when {
                        noteDialogIsChildContext -> {
                            actions.onSymptomDayLongPress(date, note)
                        }
                        noteDialogExistingLocalMark != null -> {
                            actions.onUpdateSymptomMarkNote(date, note)
                        }
                        noteDialogExistingRemoteMark != null -> {
                            val updated = noteDialogExistingRemoteMark!!.copy(notes = note)
                            actions.onUpdateRemoteOwnMark(updated)
                        }
                        else -> {
                            actions.onToggleSymptomMark(date, note)
                        }
                    }
                    resetNoteDialog()
                }) { Text(if (isEditing) AppStrings.get("symmark.edit", lang) else AppStrings.get("symmark.save", lang)) }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)) {
                    if (isEditing) {
                        TextButton(
                            onClick = {
                                when {
                                    noteDialogIsChildContext -> {
                                        actions.onSymptomDayTap(date)
                                    }
                                    noteDialogExistingLocalMark != null -> {
                                        actions.onToggleSymptomMark(date, null)
                                    }
                                    noteDialogExistingRemoteMark != null -> {
                                        actions.onSymptomDayTap(date)
                                    }
                                }
                                resetNoteDialog()
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) { Text(AppStrings.get("symmark.delete", lang)) }
                    }
                    TextButton(onClick = { resetNoteDialog() }) { Text(AppStrings.get("symmark.cancel", lang)) }
                }
            }
        )
    }

    val isLandscape = rememberIsLandscape()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(if (isLandscape) SymptomCalendarDefaults.SCREEN_PADDING_LANDSCAPE else SymptomCalendarDefaults.SCREEN_PADDING),
        verticalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_NORMAL)
    ) {
        when (val calendarState = state.calendarState) {
            is CalendarUiState.Loading -> Box(
                modifier         = Modifier.fillMaxWidth().height(SymptomCalendarDefaults.LOADING_BOX_HEIGHT),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }

            is CalendarUiState.Ready -> {
                SymptomCalendarGrid(
                    state            = calendarState,
                    markedDates      = markedDates,
                    onPrev           = { actions.onNavigateMonth(-1) },
                    onNext           = { actions.onNavigateMonth(1) },
                    onDayTap         = { dateStr ->
                        if (state.isSymptomTabReadOnly) return@SymptomCalendarGrid
                        
                        if (state.activeTargetUid != null) {
                            actions.onSymptomDayTap(dateStr)
                        } else {
                            val isLocalMark = dateStr in state.localMarkedDates
                            val isRemoteOnly = !isLocalMark && dateStr in state.remoteOwnSymptomDates
                            if (isRemoteOnly) {
                                actions.onSymptomDayTap(dateStr)
                            } else {
                                actions.onToggleSymptomMark(dateStr, null)
                            }
                        }
                    },
                    onDayLongPress   = { dateStr ->
                        if (state.isSymptomTabReadOnly) return@SymptomCalendarGrid
                        
                        if (state.activeTargetUid != null) {
                            val existingMark = state.activeChildSymptomMarks.find { it.date == dateStr }
                            noteDialogDate               = dateStr
                            noteDialogText               = existingMark?.notes ?: ""
                            noteDialogExistingLocalMark  = null
                            noteDialogExistingRemoteMark = existingMark
                            noteDialogIsChildContext     = true
                        } else {
                            val localMark  = state.localMarks.find { it.date == dateStr }
                            val remoteMark = if (localMark == null)
                                state.rawRemoteOwnSymptomMarks.find { it.date == dateStr } else null
                            noteDialogDate               = dateStr
                            noteDialogText               = (localMark ?: remoteMark)?.notes ?: ""
                            noteDialogExistingLocalMark  = localMark
                            noteDialogExistingRemoteMark = remoteMark
                            noteDialogIsChildContext     = false
                        }
                    },
                    onMonthSelected  = { y, m -> actions.onNavigateToMonth(y, m) }
                )

                Spacer(Modifier.height(SymptomCalendarDefaults.SPACING_NORMAL))
                SymptomCalendarLegend(monitoredSymptomLabel = monitoredSymptomLabel)
                Spacer(Modifier.height(SymptomCalendarDefaults.SPACING_COMPACT))
                if (state.isSymptomTabReadOnly) {
                    Text(
                        text  = AppStrings.get("calendar.monitored_symptom_info", lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = SymptomCalendarDefaults.ALPHA_INFO),
                        modifier = Modifier.padding(horizontal = SymptomCalendarDefaults.SPACING_COMPACT)
                    )
                } else {
                    Text(
                        text  = AppStrings.get("symmark.wellbeing_hint", lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_MUTED),
                        modifier = Modifier.padding(horizontal = SymptomCalendarDefaults.SPACING_COMPACT)
                    )
                }
            }
        }
    }
}

@Composable
private fun SymptomCalendarGrid(
    state:           CalendarUiState.Ready,
    markedDates:     Set<String>,
    onPrev:          () -> Unit,
    onNext:          () -> Unit,
    onDayTap:        (String) -> Unit,
    onDayLongPress:  (String) -> Unit,
    onMonthSelected: ((year: Int, month: Int) -> Unit)? = null
) {
    val lang = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)) {

        MonthNavigationHeader(
            year            = state.year,
            month           = state.month,
            monthLabel      = DateUtils.formatMonthLabel(state.year, state.month, lang),
            onPrev          = onPrev,
            onNext          = onNext,
            onMonthSelected = onMonthSelected ?: { _, _ -> }
        )

        val weekdays = AppStrings.weekdays(lang)
        Row(modifier = Modifier.fillMaxWidth()) {
            weekdays.forEach { day ->
                Text(
                    text      = day,
                    style     = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    modifier  = Modifier.weight(1f)
                )
            }
        }

        val rows = state.days.chunked(7)
        rows.forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    SymptomDayCell(
                        day      = day,
                        isMarked = day.dateStr in markedDates,
                        modifier = Modifier.weight(1f),
                        onTap         = { if (!day.isPadding) onDayTap(day.dateStr) },
                        onLongPress   = { if (!day.isPadding) onDayLongPress(day.dateStr) }
                    )
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SymptomDayCell(
    day:          CalendarDay,
    isMarked:     Boolean,
    modifier:     Modifier = Modifier,
    onTap:        () -> Unit,
    onLongPress:  () -> Unit
) {
    val isLandscape    = rememberIsLandscape()
    val isActualTablet = rememberIsActualTablet()
    val cellRatio      = when {
        isActualTablet && isLandscape -> SymptomCalendarDefaults.RATIO_TABLET_LANDSCAPE
        isActualTablet                -> SymptomCalendarDefaults.RATIO_TABLET_PORTRAIT
        isLandscape                   -> SymptomCalendarDefaults.RATIO_PHONE_LANDSCAPE
        else                          -> SymptomCalendarDefaults.RATIO_PHONE_PORTRAIT
    }
    val bgColor = when {
        isMarked  -> SymptomMarkColor.copy(alpha = SymptomCalendarDefaults.ALPHA_BACKGROUND)
        else      -> Color.Transparent
    }

    Box(
        modifier = modifier
            .aspectRatio(cellRatio)
            .padding(if (isLandscape) SymptomCalendarDefaults.CELL_PADDING_LANDSCAPE else SymptomCalendarDefaults.CELL_PADDING_PORTRAIT)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .then(
                if (day.isToday) Modifier.border(
                    SymptomCalendarDefaults.TODAY_BORDER_WIDTH, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)
                ) else Modifier
            )
            .combinedClickable(
                enabled = !day.isPadding,
                onClick = onTap,
                onLongClick = onLongPress
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!day.isPadding && day.activeMedications.isNotEmpty()) {
            MedicationLeftStrip(medications = day.activeMedications)
        }
        if (!day.isPadding) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (isMarked) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        modifier = Modifier.size(if (isLandscape) SymptomCalendarDefaults.X_MARK_SIZE_LANDSCAPE else SymptomCalendarDefaults.X_MARK_SIZE_PORTRAIT),
                        tint = SymptomMarkColor
                    )
                } else {
                    Text(
                        text      = day.dayNum.toString(),
                        style     = MaterialTheme.typography.bodySmall,
                        fontSize  = if (isLandscape) 10.sp else MaterialTheme.typography.bodySmall.fontSize,
                        fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                        color     = if (day.isToday) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface
                    )
                }

                if (day.oieMaxSeverity != OieSeverity.NONE) {
                    Box(
                        modifier = Modifier
                            .size(SymptomCalendarDefaults.OIE_DOT_SIZE)
                            .clip(CircleShape)
                            .background(day.oieMaxSeverity.color)
                    )
                }
            }
        }
    }
}

@Composable
private fun SymptomCalendarLegend(monitoredSymptomLabel: String? = null) {
    val lang = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)) {
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_WIDE)
        ) {
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)
            ) {
                Box(
                    modifier = Modifier
                        .size(SymptomCalendarDefaults.LEGEND_ICON_SIZE)
                        .clip(RoundedCornerShape(4.dp))
                        .background(SymptomMarkColor.copy(alpha = SymptomCalendarDefaults.ALPHA_BACKGROUND)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        modifier = Modifier.size(SymptomCalendarDefaults.X_MARK_SIZE_LEGEND),
                        tint = SymptomMarkColor
                    )
                }
                Text(
                    text  = if (monitoredSymptomLabel != null) monitoredSymptomLabel
                            else AppStrings.get("calendar.symptom_day_legend", lang),
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_SECONDARY),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)
            ) {
                Box(
                    modifier = Modifier
                        .size(SymptomCalendarDefaults.OIE_LEGEND_DOT_SIZE)
                        .clip(CircleShape)
                        .background(SeverityHigh)
                )
                Text(
                    text     = AppStrings.get("calendar.legend.oie", lang),
                    style    = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_SECONDARY)
                )
            }
        }
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_WIDE.minus(4.dp))
        ) {
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SymptomCalendarDefaults.SPACING_COMPACT)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = SymptomCalendarDefaults.MED_STRIP_WIDTH, height = SymptomCalendarDefaults.MED_STRIP_HEIGHT)
                        .background(MedicationBlue.copy(alpha = MedicationStripAlpha))
                )
                Text(
                    text     = AppStrings.get("calendar.med_active_legend", lang),
                    style    = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = SymptomCalendarDefaults.ALPHA_SECONDARY)
                )
            }
        }
    }
}
