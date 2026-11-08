package ee.nano.ui.diary

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.StudyVariant
import ee.nano.ui.common.TabLabel
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.SharedContextExpandedControls
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.theme.AppIcons
import ee.nano.util.NicknameKind
import ee.nano.util.displayNickname
import ee.nano.util.ownDisplayName
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarSectionView(
    state: CalendarSectionState,
    actions: CalendarSectionActions,
    modifier: Modifier = Modifier,
    studyVariant: StudyVariant = StudyVariant.A
) {
    val compactHeight = rememberIsCompactHeight()
    val screenPadding = if (compactHeight) SymptomCalendarDefaults.SCREEN_PADDING_COMPACT_HEIGHT else SymptomCalendarDefaults.SCREEN_PADDING
    val lang = LocalAppLanguage.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Column(modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection)) {

        AdaptiveTopBar(
            title = AppStrings.get("calendar.title", lang),
            compactHeight = compactHeight,
            centerContent = {
                CompactSharedContextSummary(
                    selectedContext = state.selectedContext,
                    profile = state.activeProfile,
                    linkedChildren = state.linkedChildren,
                    dependents = state.dependents,
                    showPlace = true,
                    showPeriod = false,
                    onExpandControls = { actions.onUpdateHeader(true) }
                )
            },
            actions = {
                IconButton(onClick = { actions.onUpdateHeader(!state.headerExpanded) }) {
                    Icon(
                        imageVector = if (state.headerExpanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                        contentDescription = if (state.headerExpanded) AppStrings.get("calendar.collapse_header", lang)
                        else AppStrings.get("calendar.expand_header", lang)
                    )
                }
            },
            scrollBehavior = scrollBehavior,
            onLanguageChanged = actions.onLanguageChanged
        )

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                if (studyVariant == StudyVariant.A) DiaryTabRow(state.activeSubTab, actions.onSubTabChanged)

                if (state.isInactive) {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(Spacing.sm),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                        ) {
                            Icon(AppIcons.Pending, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text(
                                text = diaryReadOnlyMessage(state.readOnlyReason, lang),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                if (state.writeRejected) {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(Spacing.sm),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                        ) {
                            Icon(AppIcons.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Text(
                                text = AppStrings.get("sync.write_rejected", lang),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = actions.onDismissWriteRejected) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = AppStrings.get("action.close", lang),
                                    tint = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = state.headerExpanded,
                    enter   = expandVertically() + fadeIn(),
                    exit    = shrinkVertically() + fadeOut()
                ) {
                    SharedContextExpandedControls(
                        selectedContext = state.selectedContext,
                        profile = state.activeProfile,
                        linkedChildren = state.linkedChildren,
                        dependents = state.dependents,
                        onPersonTargetChanged = actions.onPersonTargetChanged,
                        onDateRangePresetChanged = actions.onDateRangePresetChanged,
                        onSharedDateRangeChanged = actions.onSharedDateRangeChanged,
                        onSelectedStationChanged = actions.onSelectedStationChanged,
                        showPlace = true,
                        showDateRange = false
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    if (studyVariant == StudyVariant.B) {
                        UnifiedDiaryCalendar(state = state, actions = actions)
                    } else when (state.activeSubTab) {
                        DiarySubTab.SYMPTOM -> {
                            SymptomMarkCalendar(
                                state = state,
                                actions = actions
                            )
                        }

                        DiarySubTab.ALLERGY -> {
                            when (val calendarState = state.calendarState) {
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
                                        .padding(vertical = screenPadding),
                                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                                ) {
                                    CalendarGrid(
                                        state            = calendarState,
                                        extraDiaryDates  = state.activeRemoteDiaryDates,
                                        extraSymptomIcons = state.activeRemoteSymptomIconsByDate,
                                        extraQuickMarks  = state.activeRemoteQuickMarksByDate,
                                        onPrev           = { actions.onNavigateMonth(-1) },
                                        onNext           = { actions.onNavigateMonth(1) },
                                        onDayTap         = { actions.onDayTap(it) },
                                        onMonthSelected  = { y, m -> actions.onNavigateToMonth(y, m) }
                                    )

                                    Column(
                                        modifier = Modifier.padding(horizontal = screenPadding),
                                        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                                    ) {
                                        Spacer(Modifier.height(Spacing.sm))
                                        CalendarLegend()
                                        SymptomCatalogSection(
                                            symptoms = state.allSymptoms,
                                            onAdd = actions.onAddCustomSymptom,
                                            onUpdate = actions.onUpdateSymptomRecord,
                                            onDelete = actions.onDeleteSymptomRecord,
                                            readOnly = state.isInactive
                                        )
                                    }
                                }
                            }
                        }

                        DiarySubTab.MEDICATION -> {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    when (val calendarState = state.calendarState) {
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
                                                    .padding(vertical = screenPadding),
                                                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                                            ) {
                                                MedicationCalendarGrid(
                                                    state                = calendarState,
                                                    today                = state.currentDay,
                                                    extraMedicationEntries = state.mergedEntries.filter { it.id !in state.localEntryIds },
                                                    extraMedicationRecords = state.mergedRemoteRecordMap,
                                                    onPrev          = { actions.onNavigateMonth(-1) },
                                                    onNext          = { actions.onNavigateMonth(1) },
                                                    onDayTap        = { actions.onDayMedicationsTap(it) },
                                                    onMonthSelected = { y, m -> actions.onNavigateToMonth(y, m) }
                                                )
                                                Column(
                                                    modifier = Modifier.padding(horizontal = screenPadding),
                                                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                                                ) {
                                                    Spacer(Modifier.height(Spacing.sm))
                                                    MedicationCalendarLegend()
                                                    Spacer(Modifier.height(Spacing.sm))
                                                    MedicationListSection(
                                                        entries        = state.mergedEntries,
                                                        medications    = state.mergedMedications,
                                                        onEdit         = { actions.onEditMedicationEntry(it.id, it.targetUid) },
                                                        onDelete       = { actions.onDeleteMedicationEntry(it) },
                                                        onAdd          = { actions.onAddMedicationEntry() },
                                                        today          = state.currentDay,
                                                        takenToday     = state.mergedTakenIds,
                                                        onMarkTaken    = { actions.onMarkMedicationTaken(it) },
                                                        onUnmarkTaken  = { actions.onUnmarkMedicationTaken(it) },
                                                        onManageTakenLogs = if (state.isInactive) null
                                                                            else actions.onManageTakenLogsTap,
                                                        readOnly       = state.isInactive,
                                                        highlight      = rememberCourseHighlight(
                                                            focus          = state.courseFocus,
                                                            focused        = focusedCourse(
                                                                state.mergedEntries, state.localEntryIds, state.courseFocus, state.activeTargetUid
                                                            ),
                                                            shownTargetUid = state.activeTargetUid,
                                                            onFocusShown   = actions.onCourseFocused
                                                        )
                                                    )
                                                    MedicationCatalogSection(
                                                        medications = state.mergedMedications,
                                                        onAdd = actions.onAddCustomMedication,
                                                        onUpdate = actions.onUpdateMedicationRecord,
                                                        onDelete = actions.onDeleteMedicationRecord,
                                                        readOnly = state.isInactive
                                                    )
                                                    Spacer(Modifier.height(Spacing.sm))
                                                }
                                            }
                                        }
                                    }
                                }

                                if (state.showManageTakenLogs && !state.isInactive) {
                                    MedicationTakenLogManagementOverlay(
                                        entries                      = state.mergedEntries,
                                        medications                  = state.mergedMedications,
                                        calendarState                = state.calendarState,
                                        localEntryIds                = state.localEntryIds,
                                        activeTargetUid              = state.activeTargetUid,
                                        selectedChildUid             = state.selectedChildUid,
                                        activeRemoteMedicationTakenLogs = state.activeRemoteMedicationTakenLogs,
                                        onMarkTaken                  = actions.onMarkMedicationTakenOnDate,
                                        onUnmarkTaken                = actions.onUnmarkMedicationTakenOnDate,
                                        onEntryDelete                = { actions.onDeleteMedicationEntry(it) },
                                        onDismiss                    = { actions.onDismissManageTakenLogs() },
                                        onDeleteAllLogsInRange       = actions.onDeleteAllTakenLogsInRange,
                                        onLoadTakenLogsForEntryInRange = actions.onLoadTakenLogsForEntryInRange
                                    )
                                }

                                if (state.showMedicationPicker && !state.isInactive) {
                                    Dialog(
                                        onDismissRequest = { actions.onDismissMedicationPicker() },
                                        properties = FullScreenSheetDialogProperties
                                    ) {
                                        FullScreenSheetSystemBars()
                                        MedicationPickerSheet(
                                            medications    = state.mergedMedications,
                                            initialEntry   = state.editingEntryId?.let { id -> state.mergedEntries.find { it.id == id } },
                                            initialDate    = state.selectedDateForEntry,
                                            targetPersonName = medicationPickerPersonLabel(state, lang),
                                            onSave         = { actions.onSaveMedicationEntry(it) },
                                            onDelete       = { actions.onDeleteMedicationEntry(it) },
                                            onAddCustomMedication = { actions.onAddCustomMedication(it) },
                                            onDismiss      = { actions.onDismissMedicationPicker() }
                                        )
                                    }
                                }

                                if (state.showDayMedicationsDialog && state.selectedDateStr != null) {
                                        MedicationDayBottomSheet(
                                            allDates = state.allMedicationDates,
                                            initialDate = state.selectedDateStr,
                                            mergedEntries = state.mergedEntries,
                                            medications = state.mergedRemoteRecordMap,
                                            localEntryIds = state.localEntryIds,
                                            medicationTakenLogs = state.medicationTakenLogs,
                                            activeRemoteMedicationTakenLogs = state.activeRemoteMedicationTakenLogs,
                                            selectedChildUid = state.selectedChildUid,
                                            onMarkTaken = actions.onMarkMedicationTakenOnDate,
                                            onUnmarkTaken = actions.onUnmarkMedicationTakenOnDate,
                                            onEdit = actions.onEditMedicationEntry,
                                            onDelete = { actions.onDeleteMedicationEntry(it) },
                                            onLanguageChanged = actions.onLanguageChanged,
                                            onDismiss = { actions.onDismissDayMedications() },
                                            today = state.currentDay,
                                            readOnly = state.isInactive
                                        )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (studyVariant == StudyVariant.B) {
        UnifiedDiaryEntryHost(state = state, actions = actions)
    } else state.selectedDay?.let { data -> key(data.opening, state.activeTargetUid) {
        DiaryEntrySheet(
            initialData = data,
            allSymptoms = state.allSymptoms + data.syncedSymptomRecords,
            customIcons = state.customIcons,
            onSave = actions.onSaveDiaryEntry,
            onDelete = actions.onDeleteDiaryEntry,
            onQuickMarkInserted = actions.onQuickMarkInserted,
            onQuickMarkDeleted = actions.onQuickMarkDeleted,
            onQuickMarkUpdated = actions.onQuickMarkUpdated,
            currentPersonKey = actions.currentPersonKey,
            quickMarkStartHour = { actions.quickMarkStartHour(data.dateStr) },
            onAddCustomSymptom = actions.onAddCustomSymptom,
            onAddCustomIcon = actions.onAddCustomIcon,
            onUpdateSymptomRecord = actions.onUpdateSymptomRecord,
            onDeleteSymptomRecord = actions.onDeleteSymptomRecord,
            onDismiss   = { actions.onDismissDiarySheet() },
            readOnlyMessage = if (state.isInactive) diaryReadOnlyMessage(state.readOnlyReason, lang) else null,
            personLabel = medicationPickerPersonLabel(state, lang)
        )
    } }
}

internal fun medicationPickerPersonLabel(state: CalendarSectionState, lang: AppLanguage): String = when {
    state.selectedChildUid != null -> displayNickname(state.activeTargetName, NicknameKind.CHILD, lang)
    state.selectedDependentId != null -> displayNickname(state.activeTargetName, NicknameKind.PERSON, lang)
    else -> ownDisplayName(state.activeTargetName, lang)
}

internal fun diaryReadOnlyMessage(reason: DiaryReadOnlyReason, lang: AppLanguage): String = when (reason) {
    is DiaryReadOnlyReason.ChildInactive -> AppStrings.get("calendar.child_inactive_msg", lang)
        .replace("{name}", displayNickname(reason.childName, NicknameKind.CHILD, lang))
    DiaryReadOnlyReason.ChildLoading -> AppStrings.get("calendar.child_loading_msg", lang)
    DiaryReadOnlyReason.ChildNotLinked -> AppStrings.get("calendar.child_not_linked_msg", lang)
    DiaryReadOnlyReason.OwnAccountInactive, DiaryReadOnlyReason.None ->
        AppStrings.get("settings.account.inactive_msg", lang)
}

@Composable
internal fun DiaryTabRow(activeSubTab: DiarySubTab, onSubTabChanged: (DiarySubTab) -> Unit, modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    SecondaryTabRow(
        selectedTabIndex = DiarySubTab.entries.indexOf(activeSubTab),
        modifier         = modifier,
        containerColor   = MaterialTheme.colorScheme.surface,
        contentColor     = TabRowDefaults.primaryContentColor
    ) {
        DiarySubTab.entries.forEach { tab ->
            Tab(
                selected = tab == activeSubTab,
                onClick  = { onSubTabChanged(tab) },
                text     = { TabLabel(tab.label(lang)) }
            )
        }
    }
}
