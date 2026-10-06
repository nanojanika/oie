package ee.nano.ui.analysis

import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.sync.SyncViewModel
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.enum.AnalysisViewMode
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.SharedContextExpandedControls
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.ui.common.targetUid
import ee.nano.ui.diary.ChildFilterBar
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CorrelationSectionContent(
    syncViewModel:       SyncViewModel? = null,
    dataViewModel:       AnalysisDataViewModel? = null,
    correlationViewModel: CorrelationViewModel? = null,
    onLanguageChanged:   (AppLanguage) -> Unit,
    onOpenDiary: () -> Unit
) {
    val timelineViewModel: EffectivenessTimelineViewModel = org.koin.androidx.compose.koinViewModel()

    if (syncViewModel != null) {
        val selectedChildUids      by syncViewModel.selectedChildUids.collectAsStateWithLifecycle()
        val childrenSymptomMarks   by syncViewModel.childrenSymptomMarks.collectAsStateWithLifecycle()
        val childrenDiaryEntries   by syncViewModel.childrenDiaryEntries.collectAsStateWithLifecycle()
        val showOwnData            by syncViewModel.showOwnData.collectAsStateWithLifecycle()
        val selectedDependentIds   by syncViewModel.selectedDependentIds.collectAsStateWithLifecycle()
        val dependentSymptomMarks  by syncViewModel.dependentSymptomMarks.collectAsStateWithLifecycle()
        val dependentMedEntries    by syncViewModel.dependentMedicationEntries.collectAsStateWithLifecycle()
        val dependentMedRecords    by syncViewModel.dependentMedicationRecords.collectAsStateWithLifecycle()
        val hasLinkedParents       by syncViewModel.hasLinkedParents.collectAsStateWithLifecycle()
        val remoteOwnSymptomMarks  by syncViewModel.remoteOwnSymptomMarks.collectAsStateWithLifecycle()
        val remoteOwnMedEntries    by syncViewModel.remoteOwnMedicationEntries.collectAsStateWithLifecycle()
        val remoteOwnMedRecords    by syncViewModel.remoteOwnMedicationRecords.collectAsStateWithLifecycle()
        val childrenMedEntries     by syncViewModel.childrenMedicationEntries.collectAsStateWithLifecycle()
        val childrenMedRecords     by syncViewModel.childrenMedicationRecords.collectAsStateWithLifecycle()
        val remoteOwnDiaryEntries  by syncViewModel.remoteOwnDiaryEntries.collectAsStateWithLifecycle()
        val remoteOwnDiaryDetails  by syncViewModel.remoteOwnDiaryDetails.collectAsStateWithLifecycle()
        val childrenDiaryDetails   by syncViewModel.childrenDiaryDetails.collectAsStateWithLifecycle()
        val dependentDiaryDetails  by syncViewModel.dependentDiaryDetails.collectAsStateWithLifecycle()

        val childMarks       = selectedChildUids.flatMap { uid -> childrenSymptomMarks[uid] ?: emptyList() }
        val childDataEntries = selectedChildUids.flatMap { uid -> childrenDiaryEntries[uid] ?: emptyList() }
        val selectedDiaryDetails = selectedChildUids
            .flatMap { uid -> childrenDiaryDetails[uid] ?: emptyList() }
            .plus(selectedDependentIds.flatMap { id -> dependentDiaryDetails[id] ?: emptyList() })
        val dependentDataEntries = selectedDependentIds
            .flatMap { id -> dependentDiaryDetails[id].orEmpty().map { it.entry } }
        val externalAllergensByDate = selectedDiaryDetails
            .flatMap { detail ->
                detail.allergens.map { allergen ->
                    detail.entry.date to AllergenEvent(allergen.name, allergen.severity, allergen.category)
                }
            }
            .groupBy({ it.first }, { it.second })
        val localSymptoms by syncViewModel.allSymptoms.collectAsStateWithLifecycle()
        val ownRemoteDetails = if (hasLinkedParents) remoteOwnDiaryDetails else emptyList()
        val resolvedSynced = remember(localSymptoms, selectedDiaryDetails, ownRemoteDetails) {
            if (localSymptoms.isEmpty()) {
                fun byDate(details: List<DiaryEntryWithDetails>) = details
                    .flatMap { detail -> detail.symptoms.map { detail.entry.date to it } }
                    .groupBy({ it.first }, { it.second })
                Triple(byDate(selectedDiaryDetails), byDate(ownRemoteDetails), emptyList())
            } else {
                val catalogue = SyncedSymptomCatalogue(localSymptoms, SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
                Triple(catalogue.symptomsByDate(selectedDiaryDetails), catalogue.symptomsByDate(ownRemoteDetails), catalogue.addedRecords)
            }
        }
        val externalDiarySymptomsByDate = resolvedSynced.first
        val externalSymptomsByDate = externalDiarySymptomsByDate.mapValues { (_, symptoms) -> symptoms.map { it.symptomId } }

        val depMarks         = selectedDependentIds.flatMap { id -> dependentSymptomMarks[id] ?: emptyList() }
        val allExternalMarks = childMarks + depMarks

        val effectiveExternalDataEntries = if (hasLinkedParents)
            childDataEntries + dependentDataEntries + remoteOwnDiaryEntries
        else
            childDataEntries + dependentDataEntries
        val ownRemoteAllergensByDate = if (hasLinkedParents) {
            remoteOwnDiaryDetails
                .flatMap { detail ->
                    detail.allergens.map { allergen ->
                        detail.entry.date to AllergenEvent(allergen.name, allergen.severity, allergen.category)
                    }
                }
                .groupBy({ it.first }, { it.second })
        } else {
            emptyMap()
        }
        val ownRemoteDiarySymptomsByDate = resolvedSynced.second
        val ownRemoteSymptomIdsByDate = ownRemoteDiarySymptomsByDate.mapValues { (_, symptoms) -> symptoms.map { it.symptomId } }
        dataViewModel?.setSyncedSymptomRecords(resolvedSynced.third)

        dataViewModel?.setExternalSymptomData(allExternalMarks, effectiveExternalDataEntries, externalAllergensByDate, externalSymptomsByDate, externalDiarySymptomsByDate)
        correlationViewModel?.setExternalSymptomData(
            allExternalMarks,
            selectedChildUids.associateWith { uid -> childrenDiaryDetails[uid] ?: emptyList() } +
                selectedDependentIds.associateWith { id -> dependentDiaryDetails[id] ?: emptyList() }
        )
        dataViewModel?.setShowOwnData(showOwnData)
        correlationViewModel?.setShowOwnData(showOwnData)

        val monitoredSymptomIds by syncViewModel.monitoredSymptomIds.collectAsStateWithLifecycle()
        LaunchedEffect(monitoredSymptomIds) {
            dataViewModel?.updateMonitoredSymptomIds(monitoredSymptomIds)
        }

        val selectedContext by syncViewModel.selectedContext.collectAsStateWithLifecycle()
        LaunchedEffect(selectedContext.activePerson) {
            val uid = selectedContext.activePerson.targetUid()
            dataViewModel?.setActiveTargetUid(uid)
            correlationViewModel?.setActiveTargetUid(uid)
        }

        LaunchedEffect(selectedContext.lastMeasuredDate) {
            dataViewModel?.setLastMeasuredDate(selectedContext.lastMeasuredDate)
        }

        if (hasLinkedParents) {
            dataViewModel?.setOwnRemoteData(
                remoteOwnSymptomMarks,
                remoteOwnMedEntries,
                remoteOwnMedRecords,
                ownRemoteAllergensByDate,
                ownRemoteSymptomIdsByDate,
                ownRemoteDiarySymptomsByDate
            )
            correlationViewModel?.setOwnRemoteData(remoteOwnSymptomMarks, remoteOwnMedEntries, remoteOwnMedRecords, remoteOwnDiaryDetails)
        } else {
            dataViewModel?.clearOwnRemoteData()
            correlationViewModel?.clearOwnRemoteData()
        }

        val extMedEntries = mutableListOf<MedicationEntry>()
        val extMedRecords = mutableListOf<MedicationRecord>()
        
        selectedChildUids.forEach { uid -> 
            extMedEntries.addAll(childrenMedEntries[uid] ?: emptyList())
            extMedRecords.addAll(childrenMedRecords[uid] ?: emptyList())
        }
        selectedDependentIds.forEach { id ->
            extMedEntries.addAll(dependentMedEntries[id] ?: emptyList())
            extMedRecords.addAll(dependentMedRecords[id] ?: emptyList())
        }
        
        dataViewModel?.setExternalMedicationData(extMedEntries, extMedRecords)
        correlationViewModel?.setExternalMedicationData(extMedEntries, extMedRecords)

        val sharedStartDate by syncViewModel.sharedStartDate.collectAsStateWithLifecycle()
        val sharedEndDate   by syncViewModel.sharedEndDate.collectAsStateWithLifecycle()
        LaunchedEffect(sharedStartDate, sharedEndDate) {
            val start = sharedStartDate
            val end   = sharedEndDate
            if (start != null && end != null) {
                dataViewModel?.setDateRange(start, end)
                correlationViewModel?.setDateRange(start, end)
            }
        }
    }

    val isLandscape    = rememberIsLandscape()
    val isActualTablet = rememberIsActualTablet()
    val lang = LocalAppLanguage.current

    var localHeaderExpanded by rememberSaveable { mutableStateOf(false) }
    var selectedTabIndex by rememberSaveable { mutableStateOf(0) }
    val headerExpanded = syncViewModel?.analysisHeaderExpanded?.collectAsStateWithLifecycle()?.value ?: localHeaderExpanded

    val updateHeader = { expanded: Boolean ->
        if (syncViewModel != null) syncViewModel.setAnalysisHeaderExpanded(expanded)
        else localHeaderExpanded = expanded
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Column(modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection)) {

        AdaptiveTopBar(
            title = AppStrings.get("analysis.title", lang),
            isLandscape = isLandscape && !isActualTablet,
            centerContent = {
                if (syncViewModel != null) {
                    val selectedContext by syncViewModel.selectedContext.collectAsStateWithLifecycle()
                    val profile by syncViewModel.profile.collectAsStateWithLifecycle()
                    val linkedChildren by syncViewModel.linkedChildren.collectAsStateWithLifecycle()
                    val dependents by syncViewModel.dependents.collectAsStateWithLifecycle()

                    CompactSharedContextSummary(
                        selectedContext = selectedContext,
                        profile = profile,
                        linkedChildren = linkedChildren,
                        dependents = dependents,
                        showPlace = true,
                        onExpandControls = { updateHeader(true) }
                    )
                }
            },
            actions = {
                IconButton(onClick = { updateHeader(!headerExpanded) }) {
                    Icon(
                        imageVector        = if (headerExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (headerExpanded) AppStrings.get("analysis.collapse_header", lang)
                                             else AppStrings.get("analysis.expand_header", lang)
                    )
                }
            },
            scrollBehavior = scrollBehavior,
            onLanguageChanged = onLanguageChanged
        )

        AnimatedVisibility(
            visible = headerExpanded,
            enter   = expandVertically() + fadeIn(),
            exit    = shrinkVertically() + fadeOut()
        ) {
            if (syncViewModel != null) {
                val selectedContext by syncViewModel.selectedContext.collectAsStateWithLifecycle()
                val profile by syncViewModel.profile.collectAsStateWithLifecycle()
                val linkedChildren by syncViewModel.linkedChildren.collectAsStateWithLifecycle()
                val dependents by syncViewModel.dependents.collectAsStateWithLifecycle()

                SharedContextExpandedControls(
                    selectedContext = selectedContext,
                    profile = profile,
                    linkedChildren = linkedChildren,
                    dependents = dependents,
                    onPersonTargetChanged = { syncViewModel.selectExclusivePerson(it) },
                    onDateRangePresetChanged = { syncViewModel.setDateRangePreset(it) },
                    onSharedDateRangeChanged = { s, e, u -> syncViewModel.setSharedDateRange(s, e, u) },
                    onSelectedStationChanged = { syncViewModel.setSelectedStation(it) },
                    isLandscape = isLandscape,
                    showPlace = true
                )
            }
        }

        SecondaryTabRow(
            selectedTabIndex = selectedTabIndex,
            containerColor = MaterialTheme.colorScheme.surface,
            divider = {}
        ) {
            Tab(
                selected = selectedTabIndex == 0,
                onClick = { selectedTabIndex = 0 },
                text = { Text(AppStrings.get("analysis.overlaps_tab", lang)) }
            )
            Tab(
                selected = selectedTabIndex == 1,
                onClick = { selectedTabIndex = 1 },
                text = { Text(AppStrings.get("analysis.table_tab", lang)) }
            )
            Tab(
                selected = selectedTabIndex == 2,
                onClick = { selectedTabIndex = 2 },
                text = { Text(AppStrings.get("analysis.trends_tab", lang)) }
            )
        }

        Box(modifier = Modifier.weight(1f)) {
            when (selectedTabIndex) {
                0 -> {
                    if (correlationViewModel != null) {
                        CorrelationContent(
                            viewModel = correlationViewModel,
                            timelineViewModel = timelineViewModel,
                            onRetry = { correlationViewModel.loadCorrelation() },
                            onOpenDiary = onOpenDiary,
                            onLanguageChanged = onLanguageChanged
                        )
                    } else {
                        DataNotAvailablePlaceholder(lang)
                    }
                }
                1 -> {
                    if (dataViewModel != null) {
                        AnalysisDataContent(
                            viewModel     = dataViewModel,
                            syncViewModel = syncViewModel,
                            headerExpanded = headerExpanded,
                            forcedViewMode = AnalysisViewMode.TABLE
                        )
                    } else {
                        DataNotAvailablePlaceholder(lang)
                    }
                }
                2 -> {
                    if (dataViewModel != null) {
                        AnalysisDataContent(
                            viewModel     = dataViewModel,
                            syncViewModel = syncViewModel,
                            headerExpanded = headerExpanded,
                            forcedViewMode = AnalysisViewMode.GRAPH
                        )
                    } else {
                        DataNotAvailablePlaceholder(lang)
                    }
                }
            }
        }
    }
}

@Composable
private fun DataNotAvailablePlaceholder(lang: AppLanguage) {
    Box(
        modifier         = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text  = AppStrings.get("analysis.data_not_available", lang),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
        )
    }
}
