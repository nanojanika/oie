package ee.nano.ui.diary

import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.OieSeverity
import ee.nano.data.remote.DiaryEntryWithDetails
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.UserProfile
import ee.nano.sync.SyncViewModel
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.LanguageSwitcher
import ee.nano.ui.common.MonthNavigationHeader
import ee.nano.ui.common.SharedContextExpandedControls
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.theme.MedicationAmber
import ee.nano.ui.theme.MedicationBlue
import ee.nano.ui.theme.MedicationDistinctColors
import ee.nano.ui.theme.MedicationGrey
import ee.nano.ui.theme.MedicationPurple
import ee.nano.ui.theme.MedicationStripAlpha
import ee.nano.ui.theme.MedicationTeal
import ee.nano.ui.theme.SeverityHigh
import ee.nano.ui.theme.SeverityLow
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pending
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarSectionContent(
    viewModel:     CalendarViewModel,
    syncViewModel: SyncViewModel? = null,
    initialSubTab: DiarySubTab    = DiarySubTab.SYMPTOM,
    onLanguageChanged: (AppLanguage) -> Unit
) {
    val calendarState by viewModel.calendarState.collectAsState()
    val selectedDay   by viewModel.selectedDay.collectAsState()
    val allSymptoms   by viewModel.allSymptoms.collectAsState()

    val allMedications          by viewModel.allMedications.collectAsState()
    val allMedicationEntries    by viewModel.allMedicationEntries.collectAsState()
    val activeMedicationEntries by viewModel.activeMedicationEntries.collectAsState()
    val takenEntryIdsToday      by viewModel.takenEntryIdsToday.collectAsState()
    val currentDay              by viewModel.currentDay.collectAsState()

    var activeSubTab   by rememberSaveable { mutableStateOf(initialSubTab) }

    var showMedicationPicker    by rememberSaveable { mutableStateOf(false) }
    var editingEntryId          by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedDateForEntry    by rememberSaveable { mutableStateOf<String?>(null) }

    var localHeaderExpanded by rememberSaveable { mutableStateOf(false) }
    val headerExpanded = syncViewModel?.diaryHeaderExpanded?.collectAsState()?.value ?: localHeaderExpanded

    val updateHeader = { expanded: Boolean ->
        if (syncViewModel != null) syncViewModel.setDiaryHeaderExpanded(expanded)
        else localHeaderExpanded = expanded
    }

    val activeProfile by syncViewModel?.activeProfile?.collectAsState() ?: remember { mutableStateOf(UserProfile()) }
    val isInactive = activeProfile.isInactive

    val isSymptomTabReadOnly = isInactive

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

    val childSymptomMarksFull: List<SymptomMark> = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val marks by svm.childrenSymptomMarks.collectAsState()
            marks[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val dependentSymptomMarksFull: List<SymptomMark> = syncViewModel?.let { svm ->
        if (selectedDependentId != null) {
            val marks by svm.dependentSymptomMarks.collectAsState()
            marks[selectedDependentId] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val activeChildSymptomMarks: List<SymptomMark> = when {
        selectedChildUid    != null -> childSymptomMarksFull
        selectedDependentId != null -> dependentSymptomMarksFull
        else                        -> emptyList()
    }

    val hasLinkedParents: Boolean = syncViewModel?.let { svm ->
        val v by svm.hasLinkedParents.collectAsState()
        v
    } ?: false

    val isGuestSession: Boolean = syncViewModel?.let { svm ->
        val v by svm.isGuestSession.collectAsState()
        v
    } ?: false

    val useRemoteOwnData = (hasLinkedParents || isGuestSession) && activeTargetUid == null

    val rawRemoteOwnSymptomMarks: List<SymptomMark> = syncViewModel?.let { svm ->
        val marks by svm.remoteOwnSymptomMarks.collectAsState()
        marks
    } ?: emptyList()
    val remoteOwnSymptomDates: Set<String> = if (useRemoteOwnData)
        rawRemoteOwnSymptomMarks.map { it.date }.toSet() else emptySet()

    val rawRemoteOwnDiaryDetails: List<DiaryEntryWithDetails> = syncViewModel?.let { svm ->
        val entries by svm.remoteOwnDiaryDetails.collectAsState()
        entries
    } ?: emptyList()
    val rawRemoteOwnQuickMarks: List<QuickMark> = syncViewModel?.let { svm ->
        val marks by svm.remoteOwnQuickMarks.collectAsState()
        marks
    } ?: emptyList()

    val rawRemoteOwnMedicationEntries: List<MedicationEntry> = syncViewModel?.let { svm ->
        val entries by svm.remoteOwnMedicationEntries.collectAsState()
        entries
    } ?: emptyList()
    val remoteOwnMedicationEntries = if (useRemoteOwnData)
        rawRemoteOwnMedicationEntries else emptyList()

    val rawRemoteOwnMedicationRecords: List<MedicationRecord> = syncViewModel?.let { svm ->
        val records by svm.remoteOwnMedicationRecords.collectAsState()
        records
    } ?: emptyList()
    val remoteOwnMedicationRecords = if (useRemoteOwnData)
        rawRemoteOwnMedicationRecords else emptyList()

    val rawRemoteOwnMedicationTakenLogs: List<MedicationTakenLog> = syncViewModel?.let { svm ->
        val logs by svm.remoteOwnMedicationTakenLogs.collectAsState()
        logs
    } ?: emptyList()
    val remoteOwnMedicationTakenLogs = if (useRemoteOwnData)
        rawRemoteOwnMedicationTakenLogs else emptyList()

    val childMedicationTakenLogs: List<MedicationTakenLog> = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val logsMap by svm.childrenMedicationTakenLogs.collectAsState()
            logsMap[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val dependentMedicationTakenLogs: List<MedicationTakenLog> = syncViewModel?.let { svm ->
        if (selectedDependentId != null) {
            val logsMap by svm.dependentMedicationTakenLogs.collectAsState()
            logsMap[selectedDependentId] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val childMedicationRecords: List<MedicationRecord> = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val recordsMap by svm.childrenMedicationRecords.collectAsState()
            recordsMap[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val childMedicationEntries: List<MedicationEntry> = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val entriesMap by svm.childrenMedicationEntries.collectAsState()
            entriesMap[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val childDiaryDetails: List<DiaryEntryWithDetails> = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val entriesMap by svm.childrenDiaryDetails.collectAsState()
            entriesMap[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val childQuickMarks: List<QuickMark> = syncViewModel?.let { svm ->
        if (selectedChildUid != null) {
            val marksMap by svm.childrenQuickMarks.collectAsState()
            marksMap[selectedChildUid] ?: emptyList()
        } else emptyList()
    } ?: emptyList()

    val activeRemoteDiaryDetails: List<DiaryEntryWithDetails> = when {
        selectedChildUid != null -> childDiaryDetails
        useRemoteOwnData         -> rawRemoteOwnDiaryDetails
        else                     -> emptyList()
    }
    val activeRemoteDiaryDates: Set<String> = activeRemoteDiaryDetails
        .map { it.entry.date }
        .toSet()
    val symptomIconsById = allSymptoms.associate { it.id to it.icon }
    val activeRemoteSymptomIconsByDate: Map<String, List<String>> = activeRemoteDiaryDetails
        .flatMap { detail ->
            detail.symptoms.mapNotNull { symptom ->
                val icon = symptomIconsById[symptom.symptomId] ?: return@mapNotNull null
                detail.entry.date to icon
            }
        }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, icons) -> icons.distinct() }

    val activeRemoteQuickMarks: List<QuickMark> = when {
        selectedChildUid != null -> childQuickMarks
        useRemoteOwnData         -> rawRemoteOwnQuickMarks
        else                     -> emptyList()
    }
    val activeRemoteQuickMarksByDate: Map<String, List<String>> = activeRemoteQuickMarks
        .groupBy { it.date }
        .mapValues { (_, marks) -> marks.map { it.icon } }

    val activeRemoteMedicationEntries: List<MedicationEntry> = when {
        selectedChildUid != null -> childMedicationEntries
        useRemoteOwnData         -> remoteOwnMedicationEntries
        else                     -> emptyList()
    }
    val activeRemoteMedicationRecords: List<MedicationRecord> = when {
        selectedChildUid != null -> childMedicationRecords
        useRemoteOwnData         -> remoteOwnMedicationRecords
        else                     -> emptyList()
    }
    val activeRemoteMedicationTakenLogs: List<MedicationTakenLog> = when {
        selectedChildUid != null     -> childMedicationTakenLogs
        selectedDependentId != null -> dependentMedicationTakenLogs
        useRemoteOwnData             -> remoteOwnMedicationTakenLogs
        else                         -> emptyList()
    }

    val extraRemoteEntries = remember(remoteOwnMedicationEntries, allMedicationEntries, showOwnData, activeTargetUid) {
        val localEntryIds = allMedicationEntries.map { it.id }.toSet()
        val effectiveLocalEntryIds = if (showOwnData || activeTargetUid != null) localEntryIds else emptySet()
        remoteOwnMedicationEntries.filter { it.id !in effectiveLocalEntryIds }
    }
    val extraRemoteRecords = remember(remoteOwnMedicationRecords, allMedications, showOwnData) {
        val localRecordIds = allMedications.map { it.id }.toSet()
        val localRecordNames = allMedications.map { it.name }.toSet()
        val effectiveLocalRecordIds = if (showOwnData) localRecordIds else emptySet()
        val effectiveLocalRecordNames = if (showOwnData) localRecordNames else emptySet()
        remoteOwnMedicationRecords.filter {
            it.id !in effectiveLocalRecordIds && it.name !in effectiveLocalRecordNames
        }
    }
    val extraChildEntries = remember(childMedicationEntries, allMedicationEntries, extraRemoteEntries, showOwnData, activeTargetUid) {
        val localEntryIds = allMedicationEntries.map { it.id }.toSet()
        val effectiveLocalEntryIds = if (showOwnData || activeTargetUid != null) localEntryIds else emptySet()
        val allKnownEntryIds = effectiveLocalEntryIds + extraRemoteEntries.map { it.id }
        childMedicationEntries.filter { it.id !in allKnownEntryIds }
    }
    val extraChildRecords = remember(childMedicationRecords, allMedications, extraRemoteRecords, showOwnData) {
        val localRecordIds = allMedications.map { it.id }.toSet()
        val localRecordNames = allMedications.map { it.name }.toSet()
        val effectiveLocalRecordIds = if (showOwnData) localRecordIds else emptySet()
        val effectiveLocalRecordNames = if (showOwnData) localRecordNames else emptySet()
        val allKnownRecordIds = effectiveLocalRecordIds + extraRemoteRecords.map { it.id }
        val allKnownRecordNames = effectiveLocalRecordNames + extraRemoteRecords.map { it.name }
        childMedicationRecords.filter {
            it.id !in allKnownRecordIds && it.name !in allKnownRecordNames
        }
    }

    val mergedEntries = remember(activeTargetUid, showOwnData, allMedicationEntries, extraRemoteEntries, extraChildEntries) {
        val list = mutableListOf<MedicationEntry>()
        if (activeTargetUid != null || showOwnData) {
            list.addAll(allMedicationEntries)
        }
        list.addAll(extraRemoteEntries)
        list.addAll(extraChildEntries)
        list.toList()
    }
    val mergedMedications: List<MedicationRecord> = remember(allMedications, extraRemoteRecords, extraChildRecords) {
        val list = mutableListOf<MedicationRecord>()
        list.addAll(allMedications)
        list.addAll(extraRemoteRecords)
        list.addAll(extraChildRecords)
        list.toList()
    }
    val mergedRemoteRecordMap: Map<Long, MedicationRecord> = remember(mergedMedications) {
        mergedMedications.associateBy { it.id }
    }
    val localEntryIds = remember(allMedicationEntries) { allMedicationEntries.map { it.id }.toSet() }

    androidx.compose.runtime.LaunchedEffect(extraChildEntries, extraChildRecords, extraRemoteEntries, extraRemoteRecords) {
        viewModel.setExternalMedicationData(
            entries = extraRemoteEntries + extraChildEntries,
            records = extraRemoteRecords + extraChildRecords
        )
    }

    val linkedChildren     by syncViewModel?.linkedChildren?.collectAsState() ?: remember { mutableStateOf(emptyList()) }
    val managedDependents  by syncViewModel?.dependents?.collectAsState() ?: remember { mutableStateOf(emptyList()) }
    val activeTargetName = when {
        selectedChildUid    != null -> linkedChildren.find { it.uid == selectedChildUid }?.nickname
        selectedDependentId != null -> managedDependents.find { it.id == selectedDependentId }?.nickname
        else                        -> null
    }

    androidx.compose.runtime.LaunchedEffect(activeTargetUid, activeTargetName) {
        viewModel.setActiveTargetUid(activeTargetUid, activeTargetName)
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

    DisposableEffect(viewModel, syncViewModel, selectedChildUid, selectedDependentId) {
        if (syncViewModel != null) {
            val target = activeTargetUid
            viewModel.onMedicationEntryInserted = { entry ->
                val record = viewModel.allMedications.value
                    .firstOrNull { it.id == entry.medicationId }
                syncViewModel.uploadMedicationEntry(entry, target, record)
            }
            viewModel.onMedicationEntryUpdated = { entry ->
                val record = viewModel.allMedications.value
                    .firstOrNull { it.id == entry.medicationId }
                syncViewModel.uploadMedicationEntry(entry, target, record)
            }
            viewModel.onMedicationEntryDeleted = { id, entryTargetUid ->
                syncViewModel.deleteMedicationEntryRemote(id, entryTargetUid ?: target)
            }
            viewModel.onMedicationRecordInserted = { record ->
                syncViewModel.uploadMedicationRecord(record, target)
            }
        }
        onDispose {
            viewModel.onMedicationEntryInserted = null
            viewModel.onMedicationEntryUpdated  = null
            viewModel.onMedicationEntryDeleted  = null
            viewModel.onMedicationRecordInserted = null
        }
    }

    DisposableEffect(viewModel, syncViewModel, selectedChildUid, selectedDependentId) {
        if (syncViewModel != null) {
            val target = if (selectedDependentId == null) selectedChildUid else null
            viewModel.onDiaryEntrySaved = { entry, symptoms, allergens ->
                if (selectedDependentId == null) {
                    val symptomIds = symptoms.mapTo(mutableSetOf()) { it.symptomId }
                    val symptomRecords = viewModel.allSymptoms.value.filter { it.id in symptomIds }
                    syncViewModel.uploadDiaryEntryFull(entry, symptoms, allergens, symptomRecords, target)
                }
            }
            viewModel.onDiaryEntrySaved = { entry, symptoms, allergens ->
                if (selectedDependentId == null) {
                    val symptomIds = symptoms.mapTo(mutableSetOf()) { it.symptomId }
                    val symptomRecords = viewModel.allSymptoms.value.filter { it.id in symptomIds }
                    syncViewModel.uploadDiaryEntryFull(entry, symptoms, allergens, symptomRecords, target)
                }
            }
            viewModel.onDiaryEntryDeleted = { entryId ->
                if (selectedDependentId == null) {
                    syncViewModel.deleteDiaryEntryRemote(entryId, target)
                }
            }
            viewModel.onQuickMarkInserted = { mark ->
                if (selectedDependentId == null) {
                    syncViewModel.uploadQuickMark(mark, target)
                }
            }
            viewModel.onQuickMarkDeleted = { markId ->
                if (selectedDependentId == null) {
                    syncViewModel.deleteQuickMarkRemote(markId, target)
                }
            }
        }
        onDispose {
            viewModel.onDiaryEntrySaved = null
            viewModel.onDiaryEntryDeleted = null
            viewModel.onQuickMarkInserted = null
            viewModel.onQuickMarkDeleted = null
        }
    }

    DisposableEffect(viewModel, syncViewModel, selectedChildUid, selectedDependentId) {
        if (syncViewModel != null) {
            val target = activeTargetUid
            viewModel.onMedicationRecordUpdated = { record ->
                syncViewModel.uploadMedicationRecord(record, target)
            }
            viewModel.onMedicationRecordDeleted = { id ->
                syncViewModel.deleteMedicationRecordRemote(id, target)
            }
        }
        onDispose {
            viewModel.onMedicationRecordUpdated = null
            viewModel.onMedicationRecordDeleted = null
        }
    }

    DisposableEffect(viewModel, syncViewModel, selectedChildUid, selectedDependentId, allMedicationEntries) {
        if (syncViewModel != null) {
            val target = activeTargetUid
            viewModel.onMedicationTakenToggled = { insertedLog, deletedLogId ->
                if (insertedLog != null) {
                    val canonicalEntryId = canonicalMedicationEntryId(
                        insertedLog.medicationEntryId,
                        allMedicationEntries
                    )
                    syncViewModel.uploadMedicationTakenLog(
                        insertedLog.copy(
                            medicationEntryId = canonicalEntryId,
                            takenByUid = syncViewModel.currentUid.value
                        ),
                        target
                    )
                } else if (deletedLogId != null) {
                    syncViewModel.deleteMedicationTakenLogRemote(deletedLogId, target)
                }
            }
        }
        onDispose {
            viewModel.onMedicationTakenToggled = null
        }
    }

    DisposableEffect(viewModel, syncViewModel) {
        if (syncViewModel != null) {
            viewModel.onRemoteSymptomMarkDelete = { markId ->
                syncViewModel.currentUid.value?.let { uid ->
                    syncViewModel.syncService.deleteSymptomMarkRemote(uid, markId)
                }
            }
        }
        onDispose {
            viewModel.onRemoteSymptomMarkDelete = null
        }
    }

    val isLandscape = rememberIsLandscape()
    val lang = LocalAppLanguage.current

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Column(modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection)) {

        AdaptiveTopBar(
            title = AppStrings.get("calendar.title", lang),
            isLandscape = isLandscape,
            centerContent = {
                if (syncViewModel != null) {
                    val selectedContext by syncViewModel.selectedContext.collectAsState()
                    val profile by syncViewModel.activeProfile.collectAsState()
                    val linkedChildren by syncViewModel.linkedChildren.collectAsState()
                    val dependents by syncViewModel.dependents.collectAsState()

                    CompactSharedContextSummary(
                        selectedContext = selectedContext,
                        profile = profile,
                        linkedChildren = linkedChildren,
                        dependents = dependents,
                        showPlace = true,
                        showPeriod = false,
                        onExpandControls = { updateHeader(true) }
                    )
                }
            },
            actions = {
                IconButton(onClick = { updateHeader(!headerExpanded) }) {
                    Icon(
                        imageVector = if (headerExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (headerExpanded) AppStrings.get("calendar.collapse_header", lang)
                        else AppStrings.get("calendar.expand_header", lang)
                    )
                }
            },
            scrollBehavior = scrollBehavior,
            onLanguageChanged = onLanguageChanged
        )

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                TabRow(
                    selectedTabIndex = DiarySubTab.values().indexOf(activeSubTab),
                    containerColor   = MaterialTheme.colorScheme.surface
                ) {
                    DiarySubTab.values().forEach { tab ->
                        Tab(
                            selected = tab == activeSubTab,
                            onClick  = { activeSubTab = tab },
                            modifier = if (isLandscape) Modifier.height(32.dp) else Modifier,
                            text     = {
                                Text(
                                    text     = tab.label(lang),
                                    style    = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }

                if (isInactive) {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Pending, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text(
                                text = AppStrings.get("settings.account.inactive_msg", lang),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = headerExpanded,
                    enter   = expandVertically() + fadeIn(),
                    exit    = shrinkVertically() + fadeOut()
                ) {
                    if (syncViewModel != null) {
                        SharedContextExpandedControls(
                            syncViewModel = syncViewModel,
                            isLandscape = isLandscape,
                            showPlace = true,
                            showDateRange = false
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (activeSubTab) {
                        DiarySubTab.SYMPTOM -> {
                            SymptomMarkCalendar(
                                viewModel              = viewModel,
                                targetUid              = activeTargetUid,
                                childMarkedDates       = activeMarkedDates,
                                showOwnData            = showOwnData,
                                extraOwnMarkedDates    = remoteOwnSymptomDates,
                                remoteOwnSymptomMarks  = if (useRemoteOwnData) rawRemoteOwnSymptomMarks else emptyList(),
                                childSymptomMarks      = activeChildSymptomMarks,
                                onChildDayTap          = when {
                                    selectedChildUid != null -> { dateStr: String ->
                                        syncViewModel?.toggleChildSymptomMark(selectedChildUid, dateStr)
                                    }
                                    selectedDependentId != null -> { dateStr: String ->
                                        syncViewModel?.toggleDependentSymptomMark(selectedDependentId, dateStr)
                                    }
                                    else -> null
                                },
                                onRemoteOwnDayTap      = if (useRemoteOwnData) {
                                    { dateStr: String -> syncViewModel?.deleteOwnRemoteSymptomMarkByDate(dateStr) }
                                } else null,
                                onChildLongPress       = if (activeTargetUid != null) {
                                    { dateStr: String, note: String ->
                                        val childUid = selectedChildUid
                                        val depId    = selectedDependentId
                                        val svm = syncViewModel
                                        if (svm != null) {
                                            when {
                                                childUid != null -> {
                                                    val existing = svm.childrenSymptomMarks.value[childUid]
                                                        ?.find { it.date == dateStr }
                                                    val markToUpload = existing?.copy(notes = note)
                                                        ?: SymptomMark(
                                                            id        = System.currentTimeMillis(),
                                                            date      = dateStr,
                                                            notes     = note,
                                                            createdAt = System.currentTimeMillis()
                                                        )
                                                    svm.updateChildSymptomMark(childUid, markToUpload)
                                                }
                                                depId != null -> {
                                                    val existing = svm.dependentSymptomMarks.value[depId]
                                                        ?.find { it.date == dateStr }
                                                    val markToUpload = existing?.copy(notes = note)
                                                        ?: SymptomMark(
                                                            id        = System.currentTimeMillis(),
                                                            date      = dateStr,
                                                            notes     = note,
                                                            createdAt = System.currentTimeMillis()
                                                        )
                                                    svm.uploadDependentSymptomMark(depId, markToUpload)
                                                }
                                            }
                                        }
                                    }
                                } else null,
                                onRemoteOwnMarkUpdate  = if (useRemoteOwnData) {
                                    { updatedMark: SymptomMark ->
                                        syncViewModel?.currentUid?.value?.let { uid ->
                                            syncViewModel.onSymptomMarkToggled(uid, updatedMark, null)
                                        }
                                    }
                                } else null,
                                isReadOnly            = isSymptomTabReadOnly
                            )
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
                                        .padding(if (isLandscape) 8.dp else 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CalendarGrid(
                                        state            = state,
                                        showOwnData      = showOwnData,
                                        extraDiaryDates  = activeRemoteDiaryDates,
                                        extraSymptomIcons = activeRemoteSymptomIconsByDate,
                                        extraQuickMarks  = activeRemoteQuickMarksByDate,
                                        onPrev           = { viewModel.navigateMonth(-1) },
                                        onNext           = { viewModel.navigateMonth(1) },
                                        onDayTap         = { dateStr ->
                                            if (isInactive) return@CalendarGrid
                                            viewModel.selectDay(
                                                dateStr                 = dateStr,
                                                remoteDiaryDetails     = activeRemoteDiaryDetails,
                                                remoteQuickMarks       = activeRemoteQuickMarks,
                                                remoteMedicationEntries = activeRemoteMedicationEntries,
                                                remoteMedicationRecords = activeRemoteMedicationRecords
                                            )
                                        },
                                        onMonthSelected  = { y, m -> viewModel.navigateToMonth(y, m) }
                                    )

                                    Spacer(Modifier.height(8.dp))
                                    CalendarLegend()
                                    SymptomCatalogSection(viewModel = viewModel)
                                }
                            }
                        }

                        DiarySubTab.MEDICATION -> {
                            var showDayMedicationsDialog by rememberSaveable { mutableStateOf(false) }
                            var selectedDateStr         by rememberSaveable { mutableStateOf<String?>(null) }
                            var showManageTakenLogs     by rememberSaveable { mutableStateOf(false) }

                            val today = currentDay

                            val remoteTakenLogsForToday = activeRemoteMedicationTakenLogs.filter { it.date == today }

                            val remoteTakenIds = resolveTakenEntryIds(
                                logs = activeRemoteMedicationTakenLogs,
                                entries = mergedEntries,
                                date = today
                            )

                            val mergedTakenIds: Set<Long> = if (activeTargetUid != null || showOwnData) {
                                takenEntryIdsToday + remoteTakenIds
                            } else {
                                remoteTakenIds
                            }

                            androidx.compose.runtime.LaunchedEffect(remoteOwnMedicationEntries) {
                                if (useRemoteOwnData && !isGuestSession) {
                                    remoteOwnMedicationEntries
                                        .filter { it.reminderEnabled && it.status == MedicationStatus.ACTIVE && it.id !in localEntryIds }
                                        .forEach { viewModel.adoptRemoteMedicationEntry(it) }
                                }
                            }

                            val editingEntry = editingEntryId?.let { id -> mergedEntries.firstOrNull { it.id == id } }

                            val allMedicationDates = remember(mergedEntries, currentDay) {
                                val futureCap = DateUtils.daysAhead(365)
                                mergedEntries.flatMap { entry ->
                                    val end = entry.endDate ?: futureCap
                                    DateUtils.generateDateSequence(entry.startDate, end)
                                        .filter { entry.isActiveOnDate(it) }
                                        .toList()
                                }.distinct().sorted()
                            }

                            val medicationTakenLogs by produceState(
                                initialValue = emptyList<MedicationTakenLog>(),
                                key1 = allMedicationDates,
                                key2 = showDayMedicationsDialog
                            ) {
                                if (allMedicationDates.isNotEmpty() && showDayMedicationsDialog) {
                                    val start = allMedicationDates.first()
                                    val end   = allMedicationDates.last()
                                    value = viewModel.loadTakenLogsInRange(start, end)
                                } else {
                                    value = emptyList()
                                }
                            }

                            Box(modifier = Modifier.fillMaxSize()) {
                                Column(modifier = Modifier.fillMaxSize()) {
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
                                                    .padding(if (isLandscape) 8.dp else 16.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                MedicationCalendarGrid(
                                                    state                = state,
                                                    extraMedicationEntries = extraRemoteEntries + extraChildEntries,
                                                    extraMedicationRecords = mergedRemoteRecordMap,
                                                    onPrev          = { viewModel.navigateMonth(-1) },
                                                    onNext          = { viewModel.navigateMonth(1) },
                                                    onDayTap        = { dateStr ->
                                                        if (isInactive) return@MedicationCalendarGrid
                                                        val entriesOnDay = mergedEntries.filter { entry ->
                                                            entry.isActiveOnDate(dateStr)
                                                        }
                                                        if (entriesOnDay.isNotEmpty()) {
                                                            selectedDateStr = dateStr
                                                            showDayMedicationsDialog = true
                                                        } else {
                                                            selectedDateForEntry = dateStr
                                                            editingEntryId = null
                                                            showMedicationPicker = true
                                                        }
                                                    },
                                                    onMonthSelected = { y, m -> viewModel.navigateToMonth(y, m) }
                                                )
                                                Spacer(Modifier.height(8.dp))
                                                MedicationCalendarLegend()
                                                Spacer(Modifier.height(8.dp))
                                                MedicationListSection(
                                                    entries        = mergedEntries,
                                                    medications    = mergedMedications,
                                                    onEdit         = { entry ->
                                                        if (isInactive) return@MedicationListSection
                                                        if (entry.id in localEntryIds) {
                                                            editingEntryId = entry.id
                                                            selectedDateForEntry = null
                                                            showMedicationPicker = true
                                                        } else {
                                                            editingEntryId = entry.id
                                                            selectedDateForEntry = null
                                                            showMedicationPicker = true
                                                        }
                                                    },
                                                    onDelete       = { entry ->
                                                        if (isInactive) return@MedicationListSection
                                                        if (entry.id in localEntryIds) {
                                                            viewModel.deleteMedicationEntry(entry)
                                                        } else {
                                                            syncViewModel?.deleteMedicationEntryRemote(entry.id, entry.targetUid ?: activeTargetUid)
                                                            viewModel.deleteMedicationEntryLocal(entry.id)
                                                        }
                                                    },
                                                    onAdd          = {
                                                        if (!isInactive) {
                                                            editingEntryId = null
                                                            selectedDateForEntry = null
                                                            showMedicationPicker = true
                                                        }
                                                    },
                                                    takenToday     = mergedTakenIds,
                                                    onMarkTaken    = { entryId ->
                                                        if (isInactive) return@MedicationListSection
                                                        if (entryId in localEntryIds) {
                                                            viewModel.markMedicationTaken(entryId)
                                                        } else if (selectedChildUid != null) {
                                                            val entry = mergedEntries.firstOrNull { it.id == entryId }
                                                            val log = MedicationTakenLog(
                                                                id                = System.currentTimeMillis(),
                                                                medicationEntryId = entry?.remoteId ?: entryId,
                                                                date              = today,
                                                                takenByUid        = syncViewModel?.currentUid?.value
                                                            )
                                                            syncViewModel?.uploadMedicationTakenLog(log, selectedChildUid)
                                                        } else {
                                                            viewModel.markRemoteEntryTakenToday(
                                                                entryId,
                                                                syncViewModel?.currentUid?.value
                                                            )
                                                        }
                                                    },
                                                    onUnmarkTaken  = { entryId ->
                                                        if (isInactive) return@MedicationListSection
                                                        
                                                        if (entryId in localEntryIds) {
                                                            viewModel.unmarkMedicationTaken(entryId)
                                                        }

                                                        val entry = mergedEntries.find { it.id == entryId }
                                                        val rId = entry?.remoteId
                                                        remoteTakenLogsForToday.filter { log ->
                                                            log.medicationEntryId == entryId || (rId != null && log.medicationEntryId == rId)
                                                        }.forEach { log ->
                                                            if (selectedChildUid != null) {
                                                                syncViewModel?.deleteMedicationTakenLogRemote(log.id, selectedChildUid)
                                                            } else {
                                                                viewModel.unmarkRemoteEntryTakenToday(log.medicationEntryId, log.id)
                                                            }
                                                        }
                                                    }
                                                )
                                                MedicationCatalogSection(viewModel = viewModel)
                                                Spacer(Modifier.height(8.dp))
                                            }
                                        }
                                    }
                                }

                                if (showManageTakenLogs) {
                                    MedicationTakenLogManagementOverlay(
                                        entries                      = mergedEntries,
                                        medications                  = mergedMedications,
                                        calendarState                = calendarState,
                                        localEntryIds                = localEntryIds,
                                        viewModel                    = viewModel,
                                        syncViewModel                = syncViewModel,
                                        activeTargetUid              = activeTargetUid,
                                        selectedChildUid             = selectedChildUid,
                                        childMedicationTakenLogs     = activeRemoteMedicationTakenLogs,
                                        remoteOwnMedicationTakenLogs = emptyList(),
                                        onEntryDelete                = { entry ->
                                            if (entry.id in localEntryIds) {
                                                viewModel.deleteMedicationEntry(entry)
                                            } else {
                                                syncViewModel?.deleteMedicationEntryRemote(entry.id, entry.targetUid ?: activeTargetUid)
                                                viewModel.deleteMedicationEntryLocal(entry.id)
                                            }
                                        },
                                        onDismiss                    = { showManageTakenLogs = false }
                                    )
                                }

                                if (showMedicationPicker) {
                                    Dialog(
                                        onDismissRequest = {
                                            showMedicationPicker = false
                                            editingEntryId = null
                                            selectedDateForEntry = null
                                        },
                                        properties = DialogProperties(usePlatformDefaultWidth = false)
                                    ) {
                                        MedicationPickerSheet(
                                            medications    = mergedMedications,
                                            initialEntry   = editingEntry,
                                            initialDate    = selectedDateForEntry,
                                            targetPersonName = activeTargetName ?: activeProfile.nickname,
                                            onSave         = { entry ->
                                                val taggedEntry = entry.copy(targetUid = activeTargetUid)
                                                if (editingEntry != null) {
                                                    if (editingEntry.id in localEntryIds) {
                                                        viewModel.updateMedicationEntry(taggedEntry)
                                                    } else {
                                                        val firestoreEntry = entry.copy(
                                                            id = editingEntry.id,
                                                            targetUid = editingEntry.targetUid
                                                        )
                                                        val record = mergedMedications.firstOrNull { it.id == firestoreEntry.medicationId }
                                                        if (record != null) {
                                                            syncViewModel?.uploadMedicationEntry(firestoreEntry, activeTargetUid, record)
                                                        }
                                                    }
                                                } else {
                                                    viewModel.insertMedicationEntry(taggedEntry)
                                                }
                                                showMedicationPicker = false
                                                editingEntryId = null
                                                selectedDateForEntry = null
                                            },
                                            onDelete       = { entry ->
                                                if (entry.id in localEntryIds) {
                                                    viewModel.deleteMedicationEntry(entry)
                                                } else {
                                                    syncViewModel?.deleteMedicationEntryRemote(entry.id, entry.targetUid ?: activeTargetUid)
                                                    viewModel.deleteMedicationEntryLocal(entry.id)
                                                }
                                                showMedicationPicker = false
                                                editingEntryId = null
                                                selectedDateForEntry = null
                                            },
                                            onAddCustomMedication = { medication ->
                                                viewModel.insertMedicationRecord(medication)
                                            },
                                            onDismiss      = {
                                                showMedicationPicker = false
                                                editingEntryId = null
                                                selectedDateForEntry = null
                                            }
                                        )
                                    }
                                }

                                if (showDayMedicationsDialog && selectedDateStr != null) {
                                    MedicationDayBottomSheet(
                                        allDates = allMedicationDates,
                                        initialDate = selectedDateStr,
                                        mergedEntries = mergedEntries,
                                        medications = mergedMedications.associateBy { it.id },
                                        localEntryIds = localEntryIds,
                                        medicationTakenLogs = medicationTakenLogs,
                                        activeRemoteMedicationTakenLogs = activeRemoteMedicationTakenLogs,
                                        viewModel = viewModel,
                                        syncViewModel = syncViewModel,
                                        selectedChildUid = selectedChildUid,
                                        onEdit = { entry ->
                                            showDayMedicationsDialog = false
                                            editingEntryId = entry.id
                                            selectedDateForEntry = null
                                            showMedicationPicker = true
                                        },
                                        onDelete = { entry ->
                                            if (entry.id in localEntryIds) {
                                                viewModel.deleteMedicationEntry(entry)
                                            } else {
                                                syncViewModel?.deleteMedicationEntryRemote(entry.id, entry.targetUid ?: activeTargetUid)
                                                viewModel.deleteMedicationEntryLocal(entry.id)
                                            }
                                        },
                                        onLanguageChanged = onLanguageChanged,
                                        onDismiss = { showDayMedicationsDialog = false }
                                    )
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
