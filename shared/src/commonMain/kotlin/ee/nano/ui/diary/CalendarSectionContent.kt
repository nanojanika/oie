package ee.nano.ui.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.StudyVariant
import ee.nano.ui.common.LocalUndoController
import ee.nano.ui.common.SharedSelectionActions
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage

@Composable
fun CalendarRoute(
    viewModel:     CalendarViewModel,
    selection:     SharedSelectionActions,
    activeSubTab:  DiarySubTab,
    onSubTabChanged: (DiarySubTab) -> Unit,
    onLanguageChanged: (AppLanguage) -> Unit,
    courseFocus: CourseFocus? = null,
    onCourseFocused: () -> Unit = {},
    studyVariant: StudyVariant = StudyVariant.A
) {
    var showMedicationPicker    by rememberSaveable { mutableStateOf(false) }
    var editingEntryId          by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedDateForEntry    by rememberSaveable { mutableStateOf<String?>(null) }
    var showDayMedicationsDialog by rememberSaveable { mutableStateOf(false) }
    var selectedDateStr         by rememberSaveable { mutableStateOf<String?>(null) }
    var showManageTakenLogs     by rememberSaveable { mutableStateOf(false) }

    val uiState by remember(viewModel) { viewModel.refreshUiState() }.collectAsStateWithLifecycle()
    val state = uiState.copy(
        activeSubTab = activeSubTab,
        showMedicationPicker = showMedicationPicker,
        editingEntryId = editingEntryId,
        selectedDateForEntry = selectedDateForEntry,
        showDayMedicationsDialog = showDayMedicationsDialog,
        selectedDateStr = selectedDateStr,
        showManageTakenLogs = showManageTakenLogs,
        courseFocus = courseFocus
    )

    LaunchedEffect(showDayMedicationsDialog, showManageTakenLogs) {
        viewModel.setTakenLogsShown(showDayMedicationsDialog || showManageTakenLogs)
    }

    val actions = rememberCalendarSectionActions(
        viewModel = viewModel,
        selection = selection,
        state = state,
        onLanguageChanged = onLanguageChanged,
        onSubTabChanged = onSubTabChanged,
        onUpdateHeader = viewModel::setHeaderExpanded,
        setShowMedicationPicker = { showMedicationPicker = it },
        setEditingEntryId = { editingEntryId = it },
        setSelectedDateForEntry = { selectedDateForEntry = it },
        setShowDayMedicationsDialog = { showDayMedicationsDialog = it },
        setSelectedDateStr = { selectedDateStr = it },
        setShowManageTakenLogs = { showManageTakenLogs = it },
        onCourseFocused = onCourseFocused
    )

    val closeSheets = {
        showMedicationPicker = false
        editingEntryId = null
        selectedDateForEntry = null
        showDayMedicationsDialog = false
        showManageTakenLogs = false
        viewModel.dismissDay()
    }
    val sheetsStale = closeStaleDiarySheets(state, closeSheets)
    val shownVariant = closeDiarySheetsOnVariantChange(studyVariant, closeSheets)

    key(shownVariant.generation) {
        CompositionLocalProvider(LocalEntryAuthors provides state.entryAuthors, LocalDoseTakers provides state.doseTakers) {
            CalendarSectionView(
                state = if (sheetsStale || shownVariant.changing) state.withoutSheets() else state,
                actions = actions,
                studyVariant = studyVariant
            )
        }
    }
}

internal data class ShownStudyVariant(val generation: Int, val changing: Boolean)

@Composable
private fun closeDiarySheetsOnVariantChange(variant: StudyVariant, onClose: () -> Unit): ShownStudyVariant {
    var shownName by rememberSaveable { mutableStateOf(variant.name) }
    var generation by rememberSaveable { mutableIntStateOf(0) }
    val currentOnClose by rememberUpdatedState(onClose)
    LaunchedEffect(variant) {
        if (shownName != variant.name) {
            currentOnClose()
            generation++
            shownName = variant.name
        }
    }
    return ShownStudyVariant(generation, changing = shownName != variant.name)
}

@Composable
fun rememberCalendarSectionActions(
    viewModel: CalendarViewModel,
    selection: SharedSelectionActions,
    state: CalendarSectionState,
    onLanguageChanged: (AppLanguage) -> Unit,
    onSubTabChanged: (DiarySubTab) -> Unit,
    onUpdateHeader: (Boolean) -> Unit,
    setShowMedicationPicker: (Boolean) -> Unit,
    setEditingEntryId: (Long?) -> Unit,
    setSelectedDateForEntry: (String?) -> Unit,
    setShowDayMedicationsDialog: (Boolean) -> Unit,
    setSelectedDateStr: (String?) -> Unit,
    setShowManageTakenLogs: (Boolean) -> Unit,
    onCourseFocused: () -> Unit = {}
): CalendarSectionActions = buildCalendarSectionActions(
    courseUndo = rememberMedicationCourseUndo(viewModel),
    viewModel = viewModel,
    selection = selection,
    state = state,
    onLanguageChanged = onLanguageChanged,
    onSubTabChanged = onSubTabChanged,
    onUpdateHeader = onUpdateHeader,
    setShowMedicationPicker = setShowMedicationPicker,
    setEditingEntryId = setEditingEntryId,
    setSelectedDateForEntry = setSelectedDateForEntry,
    setShowDayMedicationsDialog = setShowDayMedicationsDialog,
    setSelectedDateStr = setSelectedDateStr,
    setShowManageTakenLogs = setShowManageTakenLogs,
    onCourseFocused = onCourseFocused
)

internal fun buildCalendarSectionActions(
    viewModel: CalendarViewModel,
    selection: SharedSelectionActions,
    state: CalendarSectionState,
    onLanguageChanged: (AppLanguage) -> Unit,
    onSubTabChanged: (DiarySubTab) -> Unit,
    onUpdateHeader: (Boolean) -> Unit,
    setShowMedicationPicker: (Boolean) -> Unit,
    setEditingEntryId: (Long?) -> Unit,
    setSelectedDateForEntry: (String?) -> Unit,
    setShowDayMedicationsDialog: (Boolean) -> Unit,
    setSelectedDateStr: (String?) -> Unit,
    setShowManageTakenLogs: (Boolean) -> Unit,
    onCourseFocused: () -> Unit = {},
    courseUndo: MedicationCourseUndo = MedicationCourseUndo.None
): CalendarSectionActions {
    return CalendarSectionActions(
        onNavigateMonth = { viewModel.navigateMonth(it) },
        onNavigateToMonth = { y, m -> viewModel.navigateToMonth(y, m) },
        onDayTap = { dateStr ->
            if (!state.isInactive) {
                viewModel.selectDay(dateStr = dateStr, synced = state.syncedDayRows())
            }
        },
        onSubTabChanged = onSubTabChanged,
        onUpdateHeader = onUpdateHeader,
        onSymptomDayTap = { dateStr, onRemoved ->
            if (!state.isInactive) {
                val childUid = state.selectedChildUid
                val depId = state.selectedDependentId
                val removed = when {
                    childUid != null -> viewModel.toggleChildSymptomMark(childUid, dateStr)
                    depId != null -> viewModel.toggleDependentSymptomMark(depId, dateStr)
                    state.useRemoteOwnData -> viewModel.deleteOwnRemoteSymptomMarkByDate(dateStr)
                    else -> null
                }
                removed?.let(onRemoved)
            }
        },
        onDeleteRemoteSymptomMark = { home, dateStr, markId, dayMarkIds ->
            if (!viewModel.isInactiveNow()) viewModel.deleteConfirmedRemoteSymptomMark(home, dateStr, markId, dayMarkIds)
        },
        onSymptomDayLongPress = { dateStr, note, stationId, openedMark ->
            !viewModel.isInactiveNow() && viewModel.saveRemoteSymptomMark(
                childUid = state.selectedChildUid,
                dependentId = state.selectedDependentId,
                dateStr = dateStr,
                note = note,
                stationId = stationId,
                openedMark = openedMark
            )
        },
        onToggleSymptomMark = { date, note, onRemoved ->
            if (!state.isInactive) viewModel.toggleSymptomMark(date, note ?: "", onRemoved)
        },
        onUpdateSymptomMarkNote = { date, note, stationId, ref, onApplied ->
            if (viewModel.isInactiveNow()) onApplied(false)
            else viewModel.updateSymptomMarkNote(date, note, stationId, ref, onApplied)
        },
        onMarkDay = { date, note, stationId ->
            if (!state.isInactive) viewModel.markDay(date, note, stationId)
        },
        onRemoveSymptomMark = { date, markId ->
            if (!state.isInactive) viewModel.removeSymptomMark(date, markId)
        },
        onRestoreDayMark = { removed, onApplied ->
            if (viewModel.isInactiveNow()) onApplied(false) else viewModel.restoreDayMark(removed, onApplied)
        },
        onUpdateRemoteOwnMark = { mark ->
            !viewModel.isInactiveNow() && viewModel.updateOwnRemoteMark(mark)
        },
        onMarkMedicationTaken = { entryId ->
            if (!state.isInactive) {
                if (entryId in state.localEntryIds) {
                    viewModel.markMedicationTaken(entryId)
                } else if (state.selectedChildUid != null) {
                    val entry = state.mergedEntries.find { it.id == entryId }
                    viewModel.markPersonEntryTaken(entry?.remoteId ?: entryId, state.selectedChildUid, state.currentDay)
                } else {
                    viewModel.markRemoteEntryTakenToday(entryId, viewModel.currentUid())
                }
            }
        },
        onUnmarkMedicationTaken = { entryId ->
            if (!state.isInactive) {
                if (entryId in state.localEntryIds) {
                    viewModel.unmarkMedicationTaken(entryId)
                }
                val entry = state.mergedEntries.find { it.id == entryId }
                courseTakenFacts(state.activeRemoteMedicationTakenLogs, entryId, entry?.remoteId, state.currentDay).forEach { log ->
                    if (state.selectedChildUid != null) {
                        viewModel.deleteMedicationTakenLogRemote(log.id, state.selectedChildUid)
                    } else if (state.selectedDependentId != null) {
                        viewModel.deleteMedicationTakenLogRemote(log.id, state.selectedDependentId)
                    } else {
                        viewModel.unmarkRemoteEntryTakenToday(log.medicationEntryId, log.id)
                    }
                }
            }
        },
        onMarkMedicationTakenOnDate = { entryId, date ->
            if (!state.isInactive) {
                if (entryId in state.localEntryIds) {
                    viewModel.markMedicationTaken(entryId, date)
                } else if (state.activeTargetUid != null) {
                    val entry = state.mergedEntries.find { it.id == entryId }
                    viewModel.markPersonEntryTaken(entry?.remoteId ?: entryId, state.activeTargetUid, date)
                } else {
                    viewModel.markRemoteEntryTakenToday(entryId, viewModel.currentUid(), date)
                }
            }
        },
        onUnmarkMedicationTakenOnDate = { entryId, logId, date ->
            if (!state.isInactive) {
                if (entryId in state.localEntryIds) {
                    viewModel.unmarkMedicationTaken(entryId, date)
                } else {
                    val entry = state.mergedEntries.find { it.id == entryId }
                    val factIds = (courseTakenFacts(state.activeRemoteMedicationTakenLogs, entryId, entry?.remoteId, date).map { it.id } + logId)
                        .filter { it != 0L }.distinct()
                    factIds.forEach { factId ->
                        if (state.activeTargetUid != null) {
                            viewModel.deleteMedicationTakenLogRemote(factId, state.activeTargetUid)
                        } else {
                            viewModel.unmarkRemoteEntryTakenToday(entryId, factId, date)
                        }
                    }
                }
            }
        },
        onEditMedicationEntry = { id, target ->
            if (state.isInactive) return@CalendarSectionActions
            setEditingEntryId(id)
            setSelectedDateForEntry(null)
            setShowMedicationPicker(true)
        },
        onDeleteMedicationEntry = { entry ->
            if (state.isInactive) return@CalendarSectionActions
            if (state.showMedicationPicker && state.editingEntryId == entry.id) {
                setShowMedicationPicker(false)
                setEditingEntryId(null)
            }
            if (entry.id in state.localEntryIds) {
                viewModel.deleteMedicationEntry(entry, courseUndo.onRemoved)
            } else {
                viewModel.deleteMedicationEntryRemote(entry.remoteId ?: entry.id, entry.targetUid ?: state.activeTargetUid)
                viewModel.deleteMedicationEntryLocal(entry.id)
            }
        },
        onAddMedicationEntry = { startDate ->
            if (state.isInactive) return@CalendarSectionActions
            setEditingEntryId(null)
            setSelectedDateForEntry(startDate)
            setShowMedicationPicker(true)
        },
        onSaveMedicationEntry = save@{ entry ->
            if (state.isInactive) {
                setShowMedicationPicker(false)
                setEditingEntryId(null)
                setSelectedDateForEntry(null)
                return@save
            }
            val taggedEntry = entry.copy(targetUid = state.activeTargetUid)
            if (state.editingEntryId != null) {
                if (state.editingEntryId in state.localEntryIds) {
                    viewModel.updateMedicationEntry(taggedEntry)
                } else {
                    val record = state.mergedMedications.find { it.id == entry.medicationId }
                    if (record != null) {
                        viewModel.uploadMedicationEntry(entry.copy(id = state.editingEntryId, targetUid = entry.targetUid), state.activeTargetUid, record)
                    }
                }
            } else {
                viewModel.insertMedicationEntry(taggedEntry, state.mergedMedications.find { it.id == entry.medicationId }, courseUndo.onAdded)
            }
            setShowMedicationPicker(false)
        },
        onAddCustomMedication = { if (!state.isInactive) viewModel.insertMedicationRecord(it) },
        onDismissMedicationPicker = {
            setShowMedicationPicker(false)
            setEditingEntryId(null)
            setSelectedDateForEntry(null)
        },
        onDayMedicationsTap = { dateStr ->
            setSelectedDateStr(dateStr)
            setShowDayMedicationsDialog(true)
        },
        onDismissDayMedications = { setShowDayMedicationsDialog(false) },
        onManageTakenLogsTap = { if (!state.isInactive) setShowManageTakenLogs(true) },
        onDismissManageTakenLogs = { setShowManageTakenLogs(false) },
        onDismissDiarySheet = { viewModel.dismissDay() },
        onLanguageChanged = onLanguageChanged,

        onPersonTargetChanged = { targetId -> selection.selectPerson(targetId) },
        onDateRangePresetChanged = { preset -> selection.selectPreset(preset) },
        onSharedDateRangeChanged = { start, end, useCustom -> selection.setRange(start, end, useCustom) },
        onSelectedStationChanged = { station -> selection.selectStation(station) },

        onAddCustomSymptom = { name, icon -> if (!state.isInactive) viewModel.addCustomSymptom(name, icon) },
        onAddCustomIcon = { icon -> if (!state.isInactive) viewModel.addCustomIcon(icon) },
        onUpdateSymptomRecord = { record -> if (!state.isInactive) viewModel.updateSymptomRecord(record) },
        onDeleteSymptomRecord = { record -> if (!state.isInactive) viewModel.deleteSymptomRecord(record) },
        onUpdateMedicationRecord = { record -> if (!state.isInactive) viewModel.updateMedicationRecord(record) },
        onDeleteMedicationRecord = { record -> if (!state.isInactive) viewModel.deleteMedicationRecord(record) },
        onSaveDiaryEntry = save@{ entry, symptoms, allergens ->
            if (state.isInactive) return@save
            viewModel.saveEntry(
                dateStr = entry.date,
                existingEntry = entry.asExistingEntryOrNull(),
                timeSlot = entry.timeSlot,
                hour = entry.hour,
                overallSeverity = entry.overallSeverity,
                notes = entry.notes,
                selectedSymptoms = symptoms.associate { it.symptomId to it.severity },
                allergens = allergens,
                stationId = entry.stationId,
                syncedSymptomRecords = state.selectedDay?.syncedSymptomRecords.orEmpty()
            )
        },
        onDeleteDiaryEntry = { _ ->
            if (!state.isInactive) state.selectedDay?.existingEntry?.let { viewModel.deleteEntry(it) }
        },
        onQuickMarkInserted = { mark ->
            if (!state.isInactive) viewModel.insertQuickMark(mark.date, mark.timeSlot, mark.hour, mark.icon, mark.stationId)
        },
        onQuickMarkDeleted = { markId ->
            if (!state.isInactive) state.selectedDay?.quickMarks?.find { it.id == markId }?.let { viewModel.deleteQuickMark(it) }
        },
        onQuickMarkUpdated = { mark, person, onApplied ->
            if (viewModel.isInactiveNow()) onApplied(false) else viewModel.updateQuickMark(mark, person, onApplied)
        },
        quickMarkStartHour = viewModel::quickMarkStartHour,
        currentPersonKey = viewModel::shownPersonKey,
        onDeleteAllTakenLogsInRange = { entryId, start, end ->
            if (!state.isInactive) viewModel.deleteAllTakenLogsInRange(entryId, start, end)
        },
        onLoadTakenLogsForEntryInRange = { entryId, start, end ->
            viewModel.loadTakenLogsForEntryInRange(entryId, start, end)
        },
        onDismissWriteRejected = { viewModel.dismissWriteRejected() },
        onCourseFocused = onCourseFocused
    )
}

@Composable
private fun rememberMedicationCourseUndo(viewModel: CalendarViewModel): MedicationCourseUndo {
    val undoController = LocalUndoController.current
    val lang = LocalAppLanguage.current
    return remember(viewModel, undoController, lang) {
        MedicationCourseUndo(
            onRemoved = { removed ->
                offerCourseRestore(undoController, removed, lang, viewModel::shownPersonKey) { course, onApplied ->
                    if (viewModel.isInactiveNow()) onApplied(false) else viewModel.restoreMedicationCourse(course, onApplied)
                }
            },
            onAdded = { added ->
                offerCourseAddUndo(undoController, added, lang, viewModel::shownPersonKey) { course ->
                    if (!viewModel.isInactiveNow()) viewModel.deleteMedicationEntry(course)
                }
            }
        )
    }
}
