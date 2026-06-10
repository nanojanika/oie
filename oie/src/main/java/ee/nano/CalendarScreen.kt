package ee.nano

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class DiarySubTab(val labelEt: String) {
    SYMPTOM("Sümptom"),
    ALLERGY("Allergia"),
    MEDICATION("Ravim")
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

    val selectedDependentId = syncViewModel?.let { svm ->
        val selectedIds by svm.selectedDependentIds.collectAsState()
        selectedIds.firstOrNull()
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

    val dependentMarkedDates: Set<String> = syncViewModel?.let { svm ->
        if (selectedDependentId != null) {
            val marks by svm.dependentSymptomMarks.collectAsState()
            marks[selectedDependentId]?.map { it.date }?.toSet() ?: emptySet()
        } else {
            emptySet()
        }
    } ?: emptySet()

    val activeTargetUid   = selectedChildUid ?: selectedDependentId
    val activeMarkedDates = when {
        selectedChildUid    != null -> childMarkedDates
        selectedDependentId != null -> dependentMarkedDates
        else                        -> emptySet()
    }

    DisposableEffect(viewModel, syncViewModel, selectedChildUid, selectedDependentId) {
        if (syncViewModel != null) {
            viewModel.onSymptomMarkToggled = { insertedMark, deletedMarkId ->
                val uid   = syncViewModel.currentUid.value ?: ""
                val depId = selectedDependentId
                if (depId != null && selectedChildUid == null) {
                    if (insertedMark != null) {
                        syncViewModel.uploadDependentSymptomMark(depId, insertedMark)
                    } else if (deletedMarkId != null) {
                        syncViewModel.deleteDependentSymptomMark(depId, deletedMarkId)
                    }
                } else {
                    val targetUid = selectedChildUid ?: uid
                    syncViewModel.onSymptomMarkToggled(targetUid, insertedMark, deletedMarkId)
                }
            }
        }
        onDispose {
            viewModel.onSymptomMarkToggled = null
        }
    }

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Column(modifier = Modifier.fillMaxSize()) {

        if (isLandscape) {
            Row(
                modifier          = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Päevik", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        } else {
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
        }

        TabRow(
            selectedTabIndex = DiarySubTab.values().indexOf(activeSubTab),
            containerColor   = MaterialTheme.colorScheme.surface
        ) {
            DiarySubTab.values().forEach { tab ->
                Tab(
                    selected = tab == activeSubTab,
                    onClick  = { activeSubTab = tab },
                    modifier = if (isLandscape) Modifier.height(32.dp) else Modifier,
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
                            val dependents     by syncViewModel.dependents.collectAsState()
                            if (linkedChildren.isNotEmpty() || dependents.isNotEmpty()) {
                                ParentCalendarOverlay(syncViewModel = syncViewModel)
                            }
                        }
                        SymptomMarkCalendar(
                            viewModel        = viewModel,
                            targetUid        = activeTargetUid,
                            childMarkedDates = activeMarkedDates,
                            showOwnData      = showOwnData,
                            onChildDayTap    = when {
                                selectedChildUid != null -> { dateStr: String ->
                                    syncViewModel!!.toggleChildSymptomMark(selectedChildUid, dateStr)
                                }
                                selectedDependentId != null -> { dateStr: String ->
                                    syncViewModel!!.toggleDependentSymptomMark(selectedDependentId, dateStr)
                                }
                                else -> null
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
                                val linkedChildren by syncViewModel.linkedChildren.collectAsState()
                                val dependents     by syncViewModel.dependents.collectAsState()
                                if (linkedChildren.isNotEmpty() || dependents.isNotEmpty()) {
                                    ParentCalendarOverlay(syncViewModel = syncViewModel)
                                }
                            }

                            CalendarGrid(
                                state            = state,
                                showOwnData      = showOwnData,
                                onPrev           = { viewModel.navigateMonth(-1) },
                                onNext           = { viewModel.navigateMonth(1) },
                                onDayTap         = { viewModel.selectDay(it) },
                                onMonthSelected  = { y, m -> viewModel.navigateToMonth(y, m) }
                            )

                            Spacer(Modifier.height(8.dp))
                            CalendarLegend()
                        }
                    }
                }

                DiarySubTab.MEDICATION -> {
                    val allMedications          by viewModel.allMedications.collectAsState()
                    val activeMedicationEntries by viewModel.activeMedicationEntries.collectAsState()
                    val takenEntryIdsToday      by viewModel.takenEntryIdsToday.collectAsState()
                    var showMedicationPicker    by remember { mutableStateOf(false) }
                    var editingEntry            by remember { mutableStateOf<MedicationEntry?>(null) }
                    var selectedDateForEntry    by remember { mutableStateOf<String?>(null) }

                    if (showMedicationPicker) {
                        MedicationPickerSheet(
                            medications    = allMedications,
                            initialEntry   = editingEntry,
                            initialDate    = selectedDateForEntry,
                            onSave         = { entry ->
                                if (editingEntry != null) viewModel.updateMedicationEntry(entry)
                                else viewModel.insertMedicationEntry(entry)
                                showMedicationPicker = false
                                editingEntry = null
                                selectedDateForEntry = null
                            },
                            onDelete       = { entry ->
                                viewModel.deleteMedicationEntry(entry)
                                showMedicationPicker = false
                                editingEntry = null
                            },
                            onAddCustomMedication = { medication ->
                                viewModel.insertMedicationRecord(medication)
                            },
                            onDismiss      = {
                                showMedicationPicker = false
                                editingEntry = null
                                selectedDateForEntry = null
                            }
                        )
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        if (syncViewModel != null) {
                            val linkedChildren by syncViewModel.linkedChildren.collectAsState()
                            val dependents     by syncViewModel.dependents.collectAsState()
                            if (linkedChildren.isNotEmpty() || dependents.isNotEmpty()) {
                                ParentCalendarOverlay(syncViewModel = syncViewModel)
                            }
                        }

                        when (val state = calendarState) {
                            is CalendarUiState.Loading -> Box(
                                modifier         = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            }

                            is CalendarUiState.Ready -> Column(
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .verticalScroll(rememberScrollState())
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MedicationCalendarGrid(
                                        state           = state,
                                        onPrev          = { viewModel.navigateMonth(-1) },
                                        onNext          = { viewModel.navigateMonth(1) },
                                        onDayTap        = { dateStr ->
                                            selectedDateForEntry = dateStr
                                            editingEntry = null
                                            showMedicationPicker = true
                                        },
                                        onMonthSelected = { y, m -> viewModel.navigateToMonth(y, m) }
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    MedicationCalendarLegend()
                                    Spacer(Modifier.height(8.dp))
                                     MedicationListSection(
                                        entries        = activeMedicationEntries,
                                        medications    = allMedications,
                                        onEdit         = { entry ->
                                            editingEntry = entry
                                            selectedDateForEntry = null
                                            showMedicationPicker = true
                                        },
                                        onDelete       = { viewModel.deleteMedicationEntry(it) },
                                        onAdd          = {
                                            editingEntry = null
                                            selectedDateForEntry = null
                                            showMedicationPicker = true
                                        },
                                        takenToday     = takenEntryIdsToday,
                                        onMarkTaken    = { viewModel.markMedicationTakenToday(it) },
                                        onUnmarkTaken  = { viewModel.unmarkMedicationTakenToday(it) }
                                    )
                                    Spacer(Modifier.height(16.dp))
                                }
                            }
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
    state:            CalendarUiState.Ready,
    showOwnData:      Boolean = true,
    onPrev:           () -> Unit,
    onNext:           () -> Unit,
    onDayTap:         (dateStr: String) -> Unit,
    onMonthSelected:  ((year: Int, month: Int) -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {

        MonthNavigationHeader(
            year             = state.year,
            month            = state.month,
            monthLabel       = state.monthLabel,
            onPrev           = onPrev,
            onNext           = onNext,
            onMonthSelected  = onMonthSelected ?: { _, _ -> }
        )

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
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Box(
        modifier = modifier
            .aspectRatio(if (isLandscape) 1.4f else 1f)
            .padding(if (isLandscape) 1.dp else 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (day.isToday) Modifier.border(
                    1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)
                ) else Modifier
            )
            .clickable(enabled = !day.isPadding, onClick = onClick),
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
                Text(
                    text      = day.dayNum.toString(),
                    style     = MaterialTheme.typography.bodySmall,
                    fontSize  = if (isLandscape) 10.sp else MaterialTheme.typography.bodySmall.fontSize,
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
                if (day.activeMedications.isNotEmpty()) {
                    Text(text = "💊", fontSize = 7.sp)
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

fun medicationCategoryColor(category: MedicationCategory): Color = when (category) {
    MedicationCategory.ANTIHISTAMINE   -> MedicationBlue
    MedicationCategory.NASAL_SPRAY     -> MedicationTeal
    MedicationCategory.EYE_DROPS       -> MedicationPurple
    MedicationCategory.CORTICOSTEROID  -> MedicationAmber
    else                               -> MedicationGrey
}

@Composable
fun BoxScope.MedicationLeftStrip(
    medications: List<MedicationDayInfo>,
    modifier:    Modifier = Modifier
) {
    val strips = medications.take(2)
    val stripWidthDp = if (strips.size >= 2) 1.5.dp else 3.dp

    Box(modifier = modifier.matchParentSize()) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val height = size.height
            strips.forEachIndexed { idx, med ->
                val color  = medicationCategoryColor(med.category)
                val xStart = idx * stripWidthDp.toPx()
                if (med.status == MedicationStatus.PLANNED) {
                    drawLine(
                        color       = color.copy(alpha = MedicationStripAlpha),
                        start       = Offset(xStart + stripWidthDp.toPx() / 2f, 0f),
                        end         = Offset(xStart + stripWidthDp.toPx() / 2f, height),
                        strokeWidth = stripWidthDp.toPx(),
                        pathEffect  = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
                    )
                } else {
                    drawRect(
                        color    = color.copy(alpha = MedicationStripAlpha),
                        topLeft  = Offset(xStart, 0f),
                        size     = androidx.compose.ui.geometry.Size(stripWidthDp.toPx(), height)
                    )
                }
            }
        }
    }
}

@Composable
private fun MedicationCalendarGrid(
    state:           CalendarUiState.Ready,
    onPrev:          () -> Unit,
    onNext:          () -> Unit,
    onDayTap:        (String) -> Unit,
    onMonthSelected: ((year: Int, month: Int) -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MonthNavigationHeader(
            year            = state.year,
            month           = state.month,
            monthLabel      = state.monthLabel,
            onPrev          = onPrev,
            onNext          = onNext,
            onMonthSelected = onMonthSelected ?: { _, _ -> }
        )
        val weekdays = listOf("E", "T", "K", "N", "R", "L", "P")
        Row(modifier = Modifier.fillMaxWidth()) {
            weekdays.forEach { d ->
                Text(
                    text      = d,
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
                    MedicationDayCell(
                        day      = day,
                        modifier = Modifier.weight(1f),
                        onClick  = { if (!day.isPadding) onDayTap(day.dateStr) }
                    )
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun MedicationDayCell(
    day:      CalendarDay,
    modifier: Modifier = Modifier,
    onClick:  () -> Unit
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Box(
        modifier = modifier
            .aspectRatio(if (isLandscape) 1.4f else 1f)
            .padding(if (isLandscape) 1.dp else 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (day.isToday) Modifier.border(
                    1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)
                ) else Modifier
            )
            .clickable(enabled = !day.isPadding, onClick = onClick),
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
                Text(
                    text      = day.dayNum.toString(),
                    style     = MaterialTheme.typography.bodySmall,
                    fontSize  = if (isLandscape) 10.sp else MaterialTheme.typography.bodySmall.fontSize,
                    fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                    color     = if (day.isToday) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface
                )
                if (day.activeMedications.isNotEmpty()) {
                    Text(text = "💊", fontSize = 9.sp)
                }
                if (day.oieMaxSeverity != OieSeverity.NONE) {
                    DotIndicator(color = day.oieMaxSeverity.color)
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MedicationListSection(
    entries:         List<MedicationEntry>,
    medications:     List<MedicationRecord>,
    onEdit:          (MedicationEntry) -> Unit,
    onDelete:        (MedicationEntry) -> Unit,
    onAdd:           () -> Unit,
    takenToday:      Set<Long>               = emptySet(),
    onMarkTaken:     ((Long) -> Unit)?       = null,
    onUnmarkTaken:   ((Long) -> Unit)?       = null
) {
    val medMap = medications.associateBy { it.id }

    val sorted = entries.sortedWith(
        compareBy { when (it.status) {
            MedicationStatus.ACTIVE    -> 0
            MedicationStatus.PLANNED   -> 1
            MedicationStatus.COMPLETED -> 2
        } }
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier              = Modifier.fillMaxWidth(),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text       = "Ravimid",
                style      = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f)
            )
            androidx.compose.material3.TextButton(onClick = onAdd) {
                Text("+ Lisa", style = MaterialTheme.typography.labelMedium)
            }
        }

        if (sorted.isEmpty()) {
            Text(
                text  = "Ravimeid pole lisatud.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            )
        } else {
            sorted.forEach { entry ->
                val record = medMap[entry.medicationId]
                val alpha  = if (entry.status == MedicationStatus.COMPLETED) 0.55f else 1.0f
                val color  = record?.let { medicationCategoryColor(it.category) } ?: MedicationGrey

                Card(
                    modifier  = Modifier.fillMaxWidth(),
                    shape     = MaterialTheme.shapes.small,
                    colors    = CardDefaults.cardColors(
                        containerColor = color.copy(alpha = 0.08f)
                    ),
                    elevation = CardDefaults.cardElevation(0.dp)
                ) {
                    Row(
                        modifier          = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text  = record?.icon?.ifEmpty { "💊" } ?: "💊",
                            fontSize = 18.sp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text  = record?.name ?: "Tundmatu ravim",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
                            )
                            val dateRange = buildString {
                                append(entry.startDate)
                                if (entry.endDate != null) append(" – ${entry.endDate}")
                                else if (entry.status == MedicationStatus.ACTIVE) append(" –")
                            }
                            Text(
                                text  = dateRange,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha * 0.65f)
                            )
                        }
                        if (entry.reminderEnabled) {
                            Icon(
                                imageVector        = Icons.Default.Notifications,
                                contentDescription = "Meeldetuletus aktiivne",
                                modifier           = Modifier.size(14.dp),
                                tint               = color.copy(alpha = 0.70f)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(color.copy(alpha = 0.20f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text  = entry.status.labelEt,
                                style = MaterialTheme.typography.labelSmall,
                                color = color,
                                fontSize = 9.sp
                            )
                        }
                        androidx.compose.material3.IconButton(
                            onClick  = { onEdit(entry) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector        = Icons.Default.ChevronRight,
                                contentDescription = "Muuda",
                                modifier           = Modifier.size(16.dp),
                                tint               = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                            )
                        }
                    }

                    if (entry.reminderEnabled && entry.status == MedicationStatus.ACTIVE && onMarkTaken != null) {
                        val isTaken = entry.id in takenToday
                        Row(
                            modifier              = Modifier
                                .fillMaxWidth()
                                .padding(start = 42.dp, bottom = 4.dp),
                            verticalAlignment     = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isTaken) {
                                Text(
                                    text  = "✓ Võetud täna",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = color.copy(alpha = 0.70f)
                                )
                                if (onUnmarkTaken != null) {
                                    androidx.compose.material3.TextButton(
                                        onClick      = { onUnmarkTaken(entry.id) },
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                            horizontal = 6.dp, vertical = 0.dp
                                        )
                                    ) {
                                        Text(
                                            text  = "Tühista",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                        )
                                    }
                                }
                            } else {
                                Button(
                                    onClick        = { onMarkTaken(entry.id) },
                                    modifier       = Modifier.height(28.dp),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                        horizontal = 10.dp, vertical = 2.dp
                                    ),
                                    colors         = ButtonDefaults.buttonColors(
                                        containerColor = color.copy(alpha = 0.15f),
                                        contentColor   = color
                                    )
                                ) {
                                    Text(
                                        text  = "Märgi võetuks",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MedicationCalendarLegend() {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 3.dp, height = 16.dp)
                        .background(MedicationBlue.copy(alpha = MedicationStripAlpha))
                )
                Text(
                    text     = "Ravim (aktiivne)",
                    style    = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                )
            }
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Canvas(modifier = Modifier.size(width = 3.dp, height = 16.dp)) {
                    drawLine(
                        color       = MedicationGrey.copy(alpha = MedicationStripAlpha),
                        start       = androidx.compose.ui.geometry.Offset(size.width / 2f, 0f),
                        end         = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height),
                        strokeWidth = size.width,
                        pathEffect  = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
                    )
                }
                Text(
                    text     = "Ravim (planeeritud)",
                    style    = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                )
            }
        }
    }
}

@Composable
private fun CalendarLegend() {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            LegendItem(color = MaterialTheme.colorScheme.primary, label = "Päevikusissekanne")
            LegendItem(color = SeverityLow,      label = "Madal õietolm")
            LegendItem(color = SeverityHigh,     label = "Kõrge õietolm")
        }
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 3.dp, height = 12.dp)
                        .background(MedicationBlue.copy(alpha = MedicationStripAlpha))
                )
                Text(
                    text     = "Ravim",
                    style    = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                )
            }
        }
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
