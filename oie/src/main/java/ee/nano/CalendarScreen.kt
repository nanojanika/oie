package ee.nano

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class DiarySubTab(val labelEt: String) {
    SYMPTOM("Sümptom"),
    ALLERGY("Allergia")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarSectionContent(
    viewModel:     CalendarViewModel,
    syncViewModel: SyncViewModel? = null,
    initialSubTab: DiarySubTab    = DiarySubTab.SYMPTOM
) {
    val calendarState by viewModel.calendarState.collectAsState()
    val selectedDay   by viewModel.selectedDay.collectAsState()

    var activeSubTab by rememberSaveable { mutableStateOf(initialSubTab) }

    val selectedChildUid = syncViewModel?.let { svm ->
        val selectedUids by svm.selectedChildUids.collectAsState()
        selectedUids.firstOrNull()
    }

    val showOwnData: Boolean = syncViewModel?.let { svm ->
        val show by svm.showOwnData.collectAsState()
        show
    } ?: true

    val childMarkedDates: Set<String> = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val marks by svm.childrenSymptomMarks.collectAsState()
            marks[selectedChildUid]?.map { it.date }?.toSet() ?: emptySet()
        } else {
            emptySet()
        }
    } ?: emptySet()

    DisposableEffect(viewModel, syncViewModel) {
        if (syncViewModel != null) {
            viewModel.onSymptomMarkToggled = { insertedMark, deletedMarkId ->
                val uid = syncViewModel.currentUid.value ?: ""
                val targetUid = selectedChildUid ?: uid
                syncViewModel.onSymptomMarkToggled(targetUid, insertedMark, deletedMarkId)
            }
        }
        onDispose {
            viewModel.onSymptomMarkToggled = null
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {

        TopAppBar(
            title = {
                Text(
                    text       = "Päevik",
                    style      = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            colors = TopAppBarDefaults.smallTopAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        TabRow(
            selectedTabIndex = DiarySubTab.values().indexOf(activeSubTab),
            containerColor   = MaterialTheme.colorScheme.surface
        ) {
            DiarySubTab.values().forEach { tab ->
                Tab(
                    selected = tab == activeSubTab,
                    onClick  = { activeSubTab = tab },
                    text     = { Text(tab.labelEt, style = MaterialTheme.typography.labelLarge) }
                )
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            when (activeSubTab) {
                DiarySubTab.SYMPTOM -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (syncViewModel != null) {
                            val linkedChildren by syncViewModel.linkedChildren.collectAsState()
                            if (linkedChildren.isNotEmpty()) {
                                ParentCalendarOverlay(syncViewModel = syncViewModel)
                            }
                        }
                        SymptomMarkCalendar(
                            viewModel        = viewModel,
                            targetUid        = selectedChildUid,
                            childMarkedDates = childMarkedDates,
                            showOwnData      = showOwnData,
                            onChildDayTap    = selectedChildUid?.let { uid ->
                                { dateStr: String ->
                                    syncViewModel!!.toggleChildSymptomMark(uid, dateStr)
                                }
                            }
                        )
                    }
                }

                DiarySubTab.ALLERGY -> {
                    when (val state = calendarState) {
                        is CalendarUiState.Loading -> Box(
                            modifier         = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }

                        is CalendarUiState.Ready -> Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (syncViewModel != null) {
                                ParentCalendarOverlay(syncViewModel = syncViewModel)
                            }

                            CalendarGrid(
                                state       = state,
                                showOwnData = showOwnData,
                                onPrev      = { viewModel.navigateMonth(-1) },
                                onNext      = { viewModel.navigateMonth(1) },
                                onDayTap    = { viewModel.selectDay(it) }
                            )

                            Spacer(Modifier.height(8.dp))
                            CalendarLegend()
                        }
                    }
                }
            }
        }
    }

    selectedDay?.let { data ->
        DiaryEntrySheet(
            viewModel   = viewModel,
            initialData = data,
            onDismiss   = { viewModel.dismissDay() }
        )
    }
}

@Composable
fun CalendarGrid(
    state:       CalendarUiState.Ready,
    showOwnData: Boolean = true,
    onPrev:      () -> Unit,
    onNext:      () -> Unit,
    onDayTap:    (dateStr: String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {

        Row(
            modifier              = Modifier.fillMaxWidth(),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onPrev) {
                Icon(Icons.Default.ChevronLeft, contentDescription = "Eelmine kuu")
            }
            Text(
                text       = state.monthLabel,
                style      = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign  = TextAlign.Center,
                modifier   = Modifier.weight(1f)
            )
            IconButton(onClick = onNext) {
                Icon(Icons.Default.ChevronRight, contentDescription = "Järgmine kuu")
            }
        }

        val weekdays = listOf("E", "T", "K", "N", "R", "L", "P")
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
                    DayCell(
                        day         = day,
                        modifier    = Modifier.weight(1f),
                        showOwnData = showOwnData,
                        onClick     = { if (!day.isPadding) onDayTap(day.dateStr) }
                    )
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DayCell(
    day:         CalendarDay,
    modifier:    Modifier = Modifier,
    showOwnData: Boolean = true,
    onClick:     () -> Unit
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .padding(2.dp)
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (day.isToday) Modifier.border(
                    1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)
                ) else Modifier
            )
            .clickable(enabled = !day.isPadding, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (!day.isPadding) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text      = day.dayNum.toString(),
                    style     = MaterialTheme.typography.bodySmall,
                    fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                    color     = if (day.isToday) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    if (day.oieMaxSeverity != OieSeverity.NONE) {
                        DotIndicator(color = day.oieMaxSeverity.color)
                    }
                    if (day.hasDiaryEntry && showOwnData) {
                        DotIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                if (day.quickMarkIcons.isNotEmpty()) {
                    QuickMarkCellRow(icons = day.quickMarkIcons)
                }
            }
        }
    }
}

@Composable
private fun QuickMarkCellRow(icons: List<String>) {
    val visible  = icons.take(2)
    val overflow = icons.size - visible.size

    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment     = Alignment.CenterVertically
    ) {
        visible.forEach { emoji ->
            Text(
                text     = emoji,
                fontSize = 8.sp,
                modifier = Modifier.padding(horizontal = 0.5.dp)
            )
        }
        if (overflow > 0) {
            Text(
                text      = "+$overflow",
                fontSize  = 7.sp,
                color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun DotIndicator(color: Color) {
    Box(
        modifier = Modifier
            .size(5.dp)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun CalendarLegend() {
    Row(
        modifier              = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        LegendItem(color = MaterialTheme.colorScheme.primary, label = "Päevikusissekanne")
        LegendItem(color = SeverityLow,      label = "Madal õietolm")
        LegendItem(color = SeverityHigh,     label = "Kõrge õietolm")
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text     = label,
            style    = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
        )
    }
}
