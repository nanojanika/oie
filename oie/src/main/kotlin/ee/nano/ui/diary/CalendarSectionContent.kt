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
                                                    viewModel.markMedicationTakenToday(entryId)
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
                                                    viewModel.unmarkMedicationTakenToday(entryId)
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

    selectedDay?.let { data ->
        DiaryEntrySheet(
            viewModel   = viewModel,
            initialData = data,
            onDismiss   = { viewModel.dismissDay() }
        )
    }
}

internal fun resolveTakenEntryIds(
    logs: List<MedicationTakenLog>,
    entries: List<MedicationEntry>,
    date: String
): Set<Long> = logs.asSequence()
    .filter { it.date == date }
    .map { log ->
        entries.firstOrNull { it.remoteId == log.medicationEntryId }?.id
            ?: entries.firstOrNull { it.id == log.medicationEntryId }?.id
            ?: log.medicationEntryId
    }
    .toSet()

internal fun medicationLogMatchesEntry(
    log: MedicationTakenLog,
    entry: MedicationEntry?
): Boolean = entry != null &&
    (log.medicationEntryId == entry.id || log.medicationEntryId == (entry.remoteId ?: entry.id))

internal fun canonicalMedicationEntryId(
    localEntryId: Long,
    entries: List<MedicationEntry>
): Long = entries.firstOrNull { it.id == localEntryId }?.remoteId ?: localEntryId

@Composable
fun CalendarGrid(
    state:            CalendarUiState.Ready,
    showOwnData:      Boolean                    = true,
    extraDiaryDates:  Set<String>               = emptyMap<String, Any>().keys,
    extraSymptomIcons: Map<String, List<String>> = emptyMap(),
    extraQuickMarks:  Map<String, List<String>>  = emptyMap(),
    onPrev:           () -> Unit,
    onNext:           () -> Unit,
    onDayTap:         (dateStr: String) -> Unit,
    onMonthSelected:  ((year: Int, month: Int) -> Unit)? = null
) {
    val lang = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {

        MonthNavigationHeader(
            year             = state.year,
            month            = state.month,
            monthLabel       = DateUtils.formatMonthLabel(state.year, state.month, lang),
            onPrev           = onPrev,
            onNext           = onNext,
            onMonthSelected  = onMonthSelected ?: { _, _ -> }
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
                    DayCell(
                        day             = day,
                        modifier        = Modifier.weight(1f),
                        showOwnData     = showOwnData,
                        extraHasDiary   = !day.isPadding && day.dateStr in extraDiaryDates,
                        extraSymptomIcons = if (!day.isPadding) extraSymptomIcons[day.dateStr] ?: emptyList() else emptyList(),
                        extraQuickIcons = if (!day.isPadding) extraQuickMarks[day.dateStr] ?: emptyList() else emptyList(),
                        onClick         = { if (!day.isPadding) onDayTap(day.dateStr) }
                    )
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DayCell(
    day:             CalendarDay,
    modifier:        Modifier = Modifier,
    showOwnData:     Boolean = true,
    extraHasDiary:   Boolean = false,
    extraSymptomIcons: List<String> = emptyList(),
    extraQuickIcons: List<String> = emptyList(),
    onClick:         () -> Unit
) {
    val isLandscape    = rememberIsLandscape()
    val isActualTablet = rememberIsActualTablet()
    val cellRatio      = when {
        isActualTablet && isLandscape -> 1.4f
        isActualTablet                -> 1.0f
        isLandscape                   -> 1.8f
        else                          -> 0.85f
    }
    Box(
        modifier = modifier
            .aspectRatio(cellRatio)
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
                    val mergedSymptomIcons = day.symptomIcons + extraSymptomIcons
                    if ((day.hasDiaryEntry || extraHasDiary) && showOwnData) {
                        if (mergedSymptomIcons.size == 1) {
                            Text(text = mergedSymptomIcons[0], fontSize = 8.sp)
                        } else {
                            Text(text = "📝", fontSize = 8.sp)
                        }
                    }
                }
                val mergedSymptomIcons = day.symptomIcons + extraSymptomIcons
                if (mergedSymptomIcons.size > 1) {
                    CalendarIconRow(icons = mergedSymptomIcons)
                }
                val mergedQuickIcons = day.quickMarkIcons + extraQuickIcons
                if (mergedQuickIcons.isNotEmpty()) {
                    CalendarIconRow(icons = mergedQuickIcons)
                }
                if (day.activeMedications.isNotEmpty()) {
                    Text(text = "💊", fontSize = 7.sp)
                }
            }
        }
    }
}

@Composable
private fun CalendarIconRow(icons: List<String>) {
    val distinct = icons.distinct()
    val visible  = distinct.take(2)
    val overflow = distinct.size - visible.size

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

fun medicationOtherColor(name: String): Color {
    val palette = listOf(
        Color(0xFF8D6E63),
        Color(0xFF78909C),
        Color(0xFFAB47BC),
        Color(0xFFEC407A),
        Color(0xFF5C6BC0),
        Color(0xFF26C6DA),
        Color(0xFFD4E157),
        Color(0xFFFF7043),
    )
    val idx = (name.hashCode().and(0x7FFFFFFF)) % palette.size
    return palette[idx]
}

fun medicationCategoryColor(category: MedicationCategory, name: String = ""): Color {
    if (name.isNotBlank()) {
        val idx = (name.hashCode().and(0x7FFFFFFF)) % MedicationDistinctColors.size
        return MedicationDistinctColors[idx]
    }
    return when (category) {
        MedicationCategory.ANTIHISTAMINE  -> MedicationBlue
        MedicationCategory.NASAL_SPRAY    -> MedicationTeal
        MedicationCategory.EYE_DROPS      -> MedicationPurple
        MedicationCategory.CORTICOSTEROID -> MedicationAmber
        MedicationCategory.DECONGESTANT   -> MedicationGrey
        MedicationCategory.IMMUNOTHERAPY  -> MedicationGrey
        MedicationCategory.OTHER          -> medicationOtherColor(name)
    }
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
                val color  = medicationCategoryColor(med.category, med.name)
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
    state:                   CalendarUiState.Ready,
    extraMedicationEntries:  List<MedicationEntry>      = emptyList(),
    extraMedicationRecords:  Map<Long, MedicationRecord> = emptyMap(),
    onPrev:          () -> Unit,
    onNext:          () -> Unit,
    onDayTap:        (String) -> Unit,
    onMonthSelected: ((year: Int, month: Int) -> Unit)? = null
) {
    val lang = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                    val extraMeds: List<MedicationDayInfo> = if (!day.isPadding && extraMedicationEntries.isNotEmpty()) {
                        extraMedicationEntries
                            .filter { entry -> entry.isActiveOnDate(day.dateStr) }
                            .mapNotNull { entry ->
                                val record = extraMedicationRecords[entry.medicationId] ?: return@mapNotNull null
                                MedicationDayInfo(
                                    entryId  = entry.id,
                                    category = record.category,
                                    status   = entry.status,
                                    name     = record.name
                                )
                            }
                    } else emptyList()
                    val dayWithExtra = if (extraMeds.isNotEmpty())
                        day.copy(activeMedications = day.activeMedications + extraMeds)
                    else day
                    MedicationDayCell(
                        day      = dayWithExtra,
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
    val isLandscape    = rememberIsLandscape()
    val isActualTablet = rememberIsActualTablet()
    val cellRatio      = when {
        isActualTablet && isLandscape -> 1.4f
        isActualTablet                -> 1.0f
        isLandscape                   -> 1.8f
        else                          -> 0.85f
    }
    Box(
        modifier = modifier
            .aspectRatio(cellRatio)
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
    val lang = LocalAppLanguage.current
    val medMap = medications.associateBy { it.id }

    val sorted = entries.sortedWith(
        compareBy<MedicationEntry> { when (it.status) {
            MedicationStatus.ACTIVE    -> 0
            MedicationStatus.PLANNED   -> 1
            MedicationStatus.COMPLETED -> 2
        } }.thenByDescending { it.startDate }
    )

    var confirmDeleteEntry by remember { mutableStateOf<MedicationEntry?>(null) }

    confirmDeleteEntry?.let { entryToDelete ->
        val deleteRecord    = medMap[entryToDelete.medicationId]
        val deleteName      = deleteRecord?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
            ?: AppStrings.get("med.unknown", lang)
        val deleteDateRange = buildString {
            append(DateUtils.isoToDisplay(entryToDelete.startDate))
            if (entryToDelete.endDate != null) append(" – ${DateUtils.isoToDisplay(entryToDelete.endDate)}")
        }
        AlertDialog(
            onDismissRequest = { confirmDeleteEntry = null },
            title            = { Text(AppStrings.get("med.delete_course_title", lang)) },
            text             = {
                Text("$deleteName\n$deleteDateRange")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDelete(entryToDelete)
                        confirmDeleteEntry = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(AppStrings.get("action.delete", lang))
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmDeleteEntry = null }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier              = Modifier.fillMaxWidth(),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text       = AppStrings.get("med.title", lang),
                style      = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f)
            )
            androidx.compose.material3.TextButton(onClick = onAdd) {
                Text(AppStrings.get("med.add_course", lang), style = MaterialTheme.typography.labelMedium)
            }
        }

        if (sorted.isEmpty()) {
            Text(
                text  = AppStrings.get("med.no_medications", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            )
        } else {
            sorted.forEach { entry ->
                val record = medMap[entry.medicationId]
                val alpha  = if (entry.status == MedicationStatus.COMPLETED) 0.55f else 1.0f
                val color  = record?.let { medicationCategoryColor(it.category, it.name) } ?: MedicationGrey
                val displayName = record?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
                    ?: AppStrings.get("med.unknown", lang)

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
                                text  = displayName,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
                            )
                            val dateRange = buildString {
                                append(DateUtils.isoToDisplay(entry.startDate))
                                if (entry.endDate != null) append(" – ${DateUtils.isoToDisplay(entry.endDate)}")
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
                                contentDescription = AppStrings.get("med.reminder_active", lang),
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
                                text  = entry.status.label(lang),
                                style = MaterialTheme.typography.labelSmall,
                                color = color,
                                fontSize = 9.sp
                            )
                        }
                        androidx.compose.material3.IconButton(
                            onClick  = { confirmDeleteEntry = entry },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector        = Icons.Default.Delete,
                                contentDescription = AppStrings.get("action.delete", lang),
                                modifier           = Modifier.size(16.dp),
                                tint               = MaterialTheme.colorScheme.error.copy(alpha = 0.70f)
                            )
                        }
                        androidx.compose.material3.IconButton(
                            onClick  = { onEdit(entry) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector        = Icons.Default.ChevronRight,
                                contentDescription = AppStrings.get("action.edit", lang),
                                modifier           = Modifier.size(16.dp),
                                tint               = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                            )
                        }
                    }

                    if (entry.status == MedicationStatus.ACTIVE && onMarkTaken != null) {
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
                                    text  = AppStrings.get("med.taken_today", lang),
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
                                            text  = AppStrings.get("med.undo_taken", lang),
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
                                        text  = AppStrings.get("med.mark_taken", lang),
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
    val lang = LocalAppLanguage.current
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
                    text     = AppStrings.get("calendar.med_active_legend", lang),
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
                    text     = AppStrings.get("calendar.med_planned_legend", lang),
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
    val lang = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            EmojiLegendItem(symbol = "📝", label = AppStrings.get("calendar.legend.diary_entry", lang))
            LegendItem(color = SeverityLow,      label = AppStrings.get("calendar.legend.oie_low", lang))
            LegendItem(color = SeverityHigh,     label = AppStrings.get("calendar.legend.oie_high", lang))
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
                    text     = AppStrings.get("calendar.legend.medication", lang),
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

@Composable
private fun EmojiLegendItem(symbol: String, label: String) {
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text = symbol, fontSize = 10.sp)
        Text(
            text     = label,
            style    = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MedicationDayBottomSheet(
    allDates:       List<String>,
    initialDate:    String?,
    mergedEntries:  List<MedicationEntry>,
    medications:    Map<Long, MedicationRecord>,
    localEntryIds:  Set<Long>,
    medicationTakenLogs: List<MedicationTakenLog>,
    activeRemoteMedicationTakenLogs: List<MedicationTakenLog>,
    viewModel:      CalendarViewModel,
    syncViewModel:  SyncViewModel?,
    selectedChildUid: String?,
    onEdit:         (MedicationEntry) -> Unit,
    onDelete:       (MedicationEntry) -> Unit,
    onLanguageChanged: (AppLanguage) -> Unit,
    onDismiss:      () -> Unit
) {
    val lang = LocalAppLanguage.current
    val sheetState = rememberModalBottomSheetState()

    val initialPage = remember(allDates, initialDate) {
        allDates.indexOfFirst { it == initialDate }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialPage) { allDates.size }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                LanguageSwitcher(
                    onLanguageChanged = onLanguageChanged,
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) { page ->
                val dateStr = allDates[page]
                val entriesOnDay = mergedEntries.filter { it.isActiveOnDate(dateStr) }

                val localTakenIds = medicationTakenLogs
                    .filter { it.date == dateStr }
                    .map { it.medicationEntryId }
                    .toSet()
                val remoteTakenIds = resolveTakenEntryIds(
                    logs = activeRemoteMedicationTakenLogs,
                    entries = mergedEntries,
                    date = dateStr
                )
                val dialogTakenEntryIds = localTakenIds + remoteTakenIds

                MedicationDayContent(
                    dateStr       = dateStr,
                    entries       = entriesOnDay,
                    medications   = medications,
                    localEntryIds = localEntryIds,
                    takenEntryIds = dialogTakenEntryIds,
                    onMarkTaken   = { entryId ->
                        if (entryId in localEntryIds) {
                            viewModel.markMedicationTakenForDate(entryId, dateStr)
                        } else {
                            val entry = mergedEntries.find { it.id == entryId }
                            val target = if (selectedChildUid != null) selectedChildUid else entry?.targetUid
                            val log = MedicationTakenLog(
                                id                = System.currentTimeMillis(),
                                medicationEntryId = entry?.remoteId ?: entryId,
                                date              = dateStr,
                                takenByUid        = syncViewModel?.currentUid?.value
                            )
                            syncViewModel?.uploadMedicationTakenLog(log, target)
                        }
                    },
                    onUnmarkTaken = { entryId ->
                        if (entryId in localEntryIds) {
                            viewModel.unmarkMedicationTakenForDate(entryId, dateStr)
                        }
                        val entry = mergedEntries.find { it.id == entryId }
                        val rId = entry?.remoteId
                        (activeRemoteMedicationTakenLogs + medicationTakenLogs).filter { log ->
                            log.date == dateStr && (log.medicationEntryId == entryId || (rId != null && log.medicationEntryId == rId))
                        }.forEach { log ->
                            if (selectedChildUid != null) {
                                syncViewModel?.deleteMedicationTakenLogRemote(log.id, selectedChildUid)
                            } else {
                                viewModel.unmarkRemoteEntryTakenToday(log.medicationEntryId, log.id)
                            }
                        }
                    },
                    onEdit        = onEdit,
                    onDelete      = onDelete,
                    lang          = lang
                )
            }
        }
    }
}

@Composable
private fun MedicationDayContent(
    dateStr:       String,
    entries:       List<MedicationEntry>,
    medications:   Map<Long, MedicationRecord>,
    localEntryIds: Set<Long>,
    takenEntryIds: Set<Long>,
    onMarkTaken:   (Long) -> Unit,
    onUnmarkTaken: (Long) -> Unit,
    onEdit:        (MedicationEntry) -> Unit,
    onDelete:      (MedicationEntry) -> Unit,
    lang:          AppLanguage
) {
    var confirmDeleteEntry by remember { mutableStateOf<MedicationEntry?>(null) }

    confirmDeleteEntry?.let { entryToDelete ->
        val record = medications[entryToDelete.medicationId]
        val displayName = record?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
            ?: AppStrings.get("med.unknown", lang)
        AlertDialog(
            onDismissRequest = { confirmDeleteEntry = null },
            title            = { Text(AppStrings.get("med.delete_course_title", lang)) },
            text             = {
                Text(
                    "$displayName\n" + buildString {
                        append(DateUtils.isoToDisplay(entryToDelete.startDate))
                        if (entryToDelete.endDate != null) append(" – ${DateUtils.isoToDisplay(entryToDelete.endDate)}")
                    }
                )
            },
            confirmButton    = {
                Button(
                    onClick = {
                        onDelete(entryToDelete)
                        confirmDeleteEntry = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(AppStrings.get("action.delete", lang)) }
            },
            dismissButton    = {
                androidx.compose.material3.TextButton(onClick = { confirmDeleteEntry = null }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    Column(
        modifier            = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = DateUtils.isoToDisplay(dateStr),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        if (entries.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().height(100.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text  = AppStrings.get("med.no_medications", lang),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                )
            }
        } else {
            entries.forEach { entry ->
                val record = medications[entry.medicationId]
                val color  = record?.let { medicationCategoryColor(it.category, it.name) } ?: MedicationGrey
                val displayName = record?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
                    ?: AppStrings.get("med.unknown", lang)
                Card(
                    modifier  = Modifier.fillMaxWidth(),
                    shape     = MaterialTheme.shapes.small,
                    colors    = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.08f)),
                    elevation = CardDefaults.cardElevation(0.dp)
                ) {
                    Row(
                        modifier              = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = record?.icon?.ifEmpty { "💊" } ?: "💊", fontSize = 18.sp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text       = displayName,
                                style      = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            val dateRange = buildString {
                                append(DateUtils.isoToDisplay(entry.startDate))
                                if (entry.endDate != null) append(" – ${DateUtils.isoToDisplay(entry.endDate)}")
                                else if (entry.status == MedicationStatus.ACTIVE) append(" –")
                            }
                            Text(
                                text  = dateRange,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(color.copy(alpha = 0.20f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text  = entry.status.label(lang),
                                style = MaterialTheme.typography.labelSmall,
                                color = color,
                                fontSize = 9.sp
                            )
                        }
                        androidx.compose.material3.IconButton(
                            onClick  = { confirmDeleteEntry = entry },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector        = Icons.Default.Delete,
                                contentDescription = AppStrings.get("action.delete", lang),
                                modifier           = Modifier.size(16.dp),
                                tint               = MaterialTheme.colorScheme.error.copy(alpha = 0.70f)
                            )
                        }
                        androidx.compose.material3.IconButton(
                            onClick  = { onEdit(entry) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector        = Icons.Default.ChevronRight,
                                contentDescription = AppStrings.get("action.edit", lang),
                                modifier           = Modifier.size(16.dp),
                                tint               = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                            )
                        }
                    }

                    val isTaken = entry.id in takenEntryIds
                    Row(
                        modifier              = Modifier
                            .fillMaxWidth()
                            .padding(start = 42.dp, bottom = 8.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isTaken) {
                            Text(
                                text  = AppStrings.get("med.taken", lang),
                                style = MaterialTheme.typography.labelSmall,
                                color = color.copy(alpha = 0.70f)
                            )
                            androidx.compose.material3.TextButton(
                                onClick        = { onUnmarkTaken(entry.id) },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                    horizontal = 6.dp, vertical = 0.dp
                                )
                            ) {
                                Text(
                                    text  = AppStrings.get("med.undo_taken", lang),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                )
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
                                    text  = AppStrings.get("med.mark_taken", lang),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MedicationTakenLogManagementOverlay(
    entries:                        List<MedicationEntry>,
    medications:                    List<MedicationRecord>,
    calendarState:                  CalendarUiState,
    localEntryIds:                  Set<Long>,
    viewModel:                      CalendarViewModel,
    syncViewModel:                  SyncViewModel?,
    activeTargetUid:                String?,
    selectedChildUid:               String?,
    childMedicationTakenLogs:       List<MedicationTakenLog>,
    remoteOwnMedicationTakenLogs:   List<MedicationTakenLog>,
    onEntryDelete:                  (MedicationEntry) -> Unit,
    onDismiss:                      () -> Unit
) {
    val lang = LocalAppLanguage.current
    val medMap = medications.associateBy { it.id }

    val manageableEntries = entries

    var selectedEntryId by rememberSaveable {
        mutableStateOf(manageableEntries.firstOrNull()?.id)
    }

    val initYear  = if (calendarState is CalendarUiState.Ready) calendarState.year
                    else java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    val initMonth = if (calendarState is CalendarUiState.Ready) calendarState.month
                    else java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) + 1
    var overlayYear  by rememberSaveable { mutableStateOf(initYear) }
    var overlayMonth by rememberSaveable { mutableStateOf(initMonth) }

    val overlayMonthStr = overlayMonth.toString().padStart(2, '0')
    val lastDayOfMonth  = java.util.Calendar.getInstance()
        .apply { set(overlayYear, overlayMonth - 1, 1) }
        .getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
    val monthStart = "$overlayYear-$overlayMonthStr-01"
    val monthEnd   = "$overlayYear-$overlayMonthStr-${lastDayOfMonth.toString().padStart(2, '0')}"

    val monthLabel = DateUtils.formatMonthLabel(overlayYear, overlayMonth, lang)

    val todayStr = java.util.Calendar.getInstance().let { c ->
        "${c.get(java.util.Calendar.YEAR)}-" +
        "${(c.get(java.util.Calendar.MONTH) + 1).toString().padStart(2, '0')}-" +
        "${c.get(java.util.Calendar.DAY_OF_MONTH).toString().padStart(2, '0')}"
    }
    val overlayDays = remember(overlayYear, overlayMonth) {
        val cal = java.util.Calendar.getInstance().apply { set(overlayYear, overlayMonth - 1, 1) }
        val firstDow    = cal.get(java.util.Calendar.DAY_OF_WEEK)
        val startOffset = (firstDow + 5) % 7
        val daysInMonth = cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
        val cells = mutableListOf<CalendarDay>()
        repeat(startOffset) { cells += CalendarDay(isPadding = true) }
        for (day in 1..daysInMonth) {
            val dateStr = "$overlayYear-$overlayMonthStr-${day.toString().padStart(2, '0')}"
            cells += CalendarDay(
                dateStr   = dateStr,
                dayNum    = day,
                isToday   = dateStr == todayStr,
                isPadding = false
            )
        }
        val trailing = (7 - cells.size % 7) % 7
        repeat(trailing) { cells += CalendarDay(isPadding = true) }
        cells
    }

    var reloadTrigger by remember { mutableStateOf(0) }

    var takenLogs by remember { mutableStateOf(emptyList<MedicationTakenLog>()) }
    androidx.compose.runtime.LaunchedEffect(
        selectedEntryId, monthStart, reloadTrigger,
        childMedicationTakenLogs, remoteOwnMedicationTakenLogs, manageableEntries
    ) {
        val entryId = selectedEntryId
        if (entryId != null) {
            val entry = manageableEntries.find { it.id == entryId }
            val rId   = entry?.remoteId
            
            takenLogs = if (entryId in localEntryIds) {
                val localLogs = viewModel.loadTakenLogsForEntryInRange(entryId, monthStart, monthEnd)
                val remoteLogs = (childMedicationTakenLogs + remoteOwnMedicationTakenLogs)
                    .filter { (it.medicationEntryId == entryId || (rId != null && it.medicationEntryId == rId)) && it.date >= monthStart && it.date <= monthEnd }
                (localLogs + remoteLogs).distinctBy { it.date }
            } else {
                (childMedicationTakenLogs + remoteOwnMedicationTakenLogs)
                    .filter { (it.medicationEntryId == entryId || (rId != null && it.medicationEntryId == rId)) && it.date >= monthStart && it.date <= monthEnd }
            }
        } else {
            takenLogs = emptyList()
        }
    }

    val takenDates = takenLogs.map { it.date }.toSet()

    var showDeleteEntryDialog   by remember { mutableStateOf(false) }
    var showDeleteAllLogsDialog by remember { mutableStateOf(false) }

    if (showDeleteEntryDialog) {
        val entry     = manageableEntries.firstOrNull { it.id == selectedEntryId }
        val entryName = entry?.let { selected ->
            medMap[selected.medicationId]?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
        } ?: "?"
        AlertDialog(
            onDismissRequest = { showDeleteEntryDialog = false },
            title            = { Text(AppStrings.get("med.delete_course_confirm", lang)) },
            text             = { Text("${AppStrings.get("med.delete_course_confirm", lang)} \"$entryName\"?") },
            confirmButton    = {
                Button(
                    onClick = {
                        showDeleteEntryDialog = false
                        if (entry != null) onEntryDelete(entry)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text(AppStrings.get("action.delete", lang)) }
            },
            dismissButton    = {
                androidx.compose.material3.TextButton(
                    onClick = { showDeleteEntryDialog = false }
                ) { Text(AppStrings.get("action.cancel", lang)) }
            }
        )
    }

    if (showDeleteAllLogsDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAllLogsDialog = false },
            title            = { Text(AppStrings.get("med.delete_all_month_doses", lang)) },
            text             = { Text("${AppStrings.get("med.delete_all_month_doses", lang)}: \"$monthLabel\"?") },
            confirmButton    = {
                Button(
                    onClick = {
                        showDeleteAllLogsDialog = false
                        val entryId = selectedEntryId ?: return@Button
                        val entry = entries.find { it.id == entryId }
                        val rId = entry?.remoteId
                        val target = selectedChildUid ?: activeTargetUid

                        if (entryId in localEntryIds) {
                            viewModel.deleteAllTakenLogsInRange(entryId, monthStart, monthEnd)
                        }
                        
                        if (syncViewModel != null) {
                            (childMedicationTakenLogs + remoteOwnMedicationTakenLogs)
                                .filter { (it.medicationEntryId == entryId || (rId != null && it.medicationEntryId == rId)) && it.date >= monthStart && it.date <= monthEnd }
                                .forEach { log -> syncViewModel.deleteMedicationTakenLogRemote(log.id, target) }
                        }
                        reloadTrigger++
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text(AppStrings.get("action.delete", lang)) }
            },
            dismissButton    = {
                androidx.compose.material3.TextButton(
                    onClick = { showDeleteAllLogsDialog = false }
                ) { Text(AppStrings.get("action.cancel", lang)) }
            }
        )
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color    = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier          = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = AppStrings.get("action.close", lang))
                }
                Text(
                    text       = AppStrings.get("med.manage_doses", lang),
                    style      = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier   = Modifier.weight(1f)
                )
            }

            if (manageableEntries.isEmpty()) {
                Text(
                    text     = AppStrings.get("med.no_local_courses", lang),
                    style    = MaterialTheme.typography.bodySmall,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    manageableEntries.forEach { entry ->
                        val label = medMap[entry.medicationId]?.let {
                            AppStrings.translateMedicationName(it.name, lang, it.isCustom)
                        } ?: AppStrings.get("med.unknown_short", lang)
                        val color = medMap[entry.medicationId]?.let {
                            medicationCategoryColor(it.category, it.name)
                        } ?: MedicationGrey
                        FilterChip(
                            selected = entry.id == selectedEntryId,
                            onClick  = { selectedEntryId = entry.id },
                            label    = { Text(label, style = MaterialTheme.typography.labelMedium) },
                            colors   = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = color.copy(alpha = 0.20f),
                                selectedLabelColor     = color
                            )
                        )
                    }
                }

                if (selectedEntryId != null) {
                    Row(
                        modifier              = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        androidx.compose.material3.TextButton(
                            onClick = { showDeleteEntryDialog = true },
                            colors  = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(AppStrings.get("med.delete_course_btn", lang), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Row(
                    modifier              = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = {
                        overlayMonth--
                        if (overlayMonth < 1) { overlayMonth = 12; overlayYear-- }
                    }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = AppStrings.get("calendar.prev_month", lang))
                    }
                    Text(
                        text       = monthLabel,
                        style      = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(onClick = {
                        overlayMonth++
                        if (overlayMonth > 12) { overlayMonth = 1; overlayYear++ }
                    }) {
                        Icon(Icons.Default.ChevronRight, contentDescription = AppStrings.get("calendar.next_month", lang))
                    }
                }

                Row(
                    modifier              = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 0.dp),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End
                ) {
                    androidx.compose.material3.TextButton(
                        onClick = {
                            val entryId = selectedEntryId ?: return@TextButton
                            if (entryId in localEntryIds) {
                                overlayDays.filter { !it.isPadding }.forEach { day ->
                                    if (day.dateStr !in takenDates) {
                                        viewModel.markMedicationTakenForDate(entryId, day.dateStr)
                                    }
                                }
                            } else if (syncViewModel != null) {
                                val target = selectedChildUid ?: activeTargetUid
                                val entry = entries.find { it.id == entryId }
                                val rId = entry?.remoteId
                                overlayDays.filter { !it.isPadding }.forEachIndexed { index, day ->
                                    if (day.dateStr !in takenDates) {
                                        val log = MedicationTakenLog(
                                            id                = System.currentTimeMillis() + index,
                                            medicationEntryId = rId ?: entryId,
                                            date              = day.dateStr,
                                            takenByUid        = syncViewModel.currentUid.value
                                        )
                                        syncViewModel.uploadMedicationTakenLog(log, target)
                                    }
                                }
                            }
                            reloadTrigger++
                        }
                    ) { Text(AppStrings.get("analysis.select_all", lang), style = MaterialTheme.typography.labelMedium) }
                    androidx.compose.material3.TextButton(
                        onClick = {
                            val entryId = selectedEntryId ?: return@TextButton
                            val entry = entries.find { it.id == entryId }
                            val rId = entry?.remoteId
                            val target = selectedChildUid ?: activeTargetUid

                            if (entryId in localEntryIds) {
                                overlayDays.filter { !it.isPadding && it.dateStr in takenDates }.forEach { day ->
                                    viewModel.unmarkMedicationTakenForDate(entryId, day.dateStr)
                                }
                            }
                            
                            if (syncViewModel != null) {
                                val entry = entries.find { it.id == entryId }
                                val rId = entry?.remoteId
                                overlayDays.filter { !it.isPadding && it.dateStr in takenDates }.forEach { day ->
                                    (childMedicationTakenLogs + remoteOwnMedicationTakenLogs)
                                        .filter { (it.medicationEntryId == entryId || (rId != null && it.medicationEntryId == rId)) && it.date == day.dateStr }
                                        .forEach { log -> syncViewModel.deleteMedicationTakenLogRemote(log.id, target) }
                                }
                            }
                            reloadTrigger++
                        }
                    ) { Text(AppStrings.get("analysis.deselect_all", lang), style = MaterialTheme.typography.labelMedium) }
                    androidx.compose.material3.TextButton(
                        onClick = { showDeleteAllLogsDialog = true },
                        colors  = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) { Text(AppStrings.get("med.delete_all", lang), style = MaterialTheme.typography.labelMedium) }
                }

                val weekdayLabels = AppStrings.weekdays(lang)
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    weekdayLabels.forEach { label ->
                        Text(
                            text      = label,
                            modifier  = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            style     = MaterialTheme.typography.labelSmall,
                            color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                        )
                    }
                }

                val selectedColor = selectedEntryId?.let { id ->
                    medMap[entries.firstOrNull { it.id == id }?.medicationId]?.let {
                        medicationCategoryColor(it.category, it.name)
                    }
                } ?: MedicationGrey

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    overlayDays.chunked(7).forEach { week ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            week.forEach { day ->
                                if (day.isPadding) {
                                    Box(modifier = Modifier.weight(1f).aspectRatio(1f))
                                } else {
                                    val isTaken = day.dateStr in takenDates
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .padding(2.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isTaken) selectedColor.copy(alpha = 0.60f)
                                                else Color.Transparent
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (!isTaken) selectedColor.copy(alpha = 0.30f)
                                                        else Color.Transparent,
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                val entryId = selectedEntryId ?: return@clickable
                                                val entry   = manageableEntries.find { it.id == entryId }
                                                val rId     = entry?.remoteId
                                                val target = selectedChildUid ?: activeTargetUid

                                                if (isTaken) {
                                                    if (entryId in localEntryIds) {
                                                        viewModel.unmarkMedicationTakenForDate(entryId, day.dateStr)
                                                    }
                                                    (childMedicationTakenLogs + remoteOwnMedicationTakenLogs)
                                                        .filter { (it.medicationEntryId == entryId || (rId != null && it.medicationEntryId == rId)) && it.date == day.dateStr }
                                                        .forEach { log ->
                                                            if (selectedChildUid != null || activeTargetUid != null) {
                                                                syncViewModel?.deleteMedicationTakenLogRemote(log.id, target)
                                                            } else {
                                                                viewModel.unmarkRemoteEntryTakenToday(log.medicationEntryId, log.id)
                                                            }
                                                        }
                                                } else {
                                                    if (entryId in localEntryIds) {
                                                        viewModel.markMedicationTakenForDate(entryId, day.dateStr)
                                                    } else if (syncViewModel != null) {
                                                        val log = MedicationTakenLog(
                                                            id                = System.currentTimeMillis(),
                                                            medicationEntryId = rId ?: entryId,
                                                            date              = day.dateStr,
                                                            takenByUid        = syncViewModel.currentUid.value
                                                        )
                                                        syncViewModel.uploadMedicationTakenLog(log, target)
                                                    }
                                                }
                                                reloadTrigger++
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text  = day.dayNum.toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isTaken) Color.White
                                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                            fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal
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
}
