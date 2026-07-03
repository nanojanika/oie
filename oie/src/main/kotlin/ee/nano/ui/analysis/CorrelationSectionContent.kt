package ee.nano.ui.analysis

import ee.nano.sync.SyncViewModel
import ee.nano.domain.model.AllergenEvent
import ee.nano.ui.common.CompactSharedContextSummary
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.diary.ChildFilterBar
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CorrelationSectionContent(
    syncViewModel:    SyncViewModel? = null,
    dataViewModel:    AnalysisDataViewModel? = null
) {
    if (syncViewModel != null) {
        val selectedChildUids      by syncViewModel.selectedChildUids.collectAsState()
        val childrenSymptomMarks   by syncViewModel.childrenSymptomMarks.collectAsState()
        val childrenDiaryEntries   by syncViewModel.childrenDiaryEntries.collectAsState()
        val showOwnData            by syncViewModel.showOwnData.collectAsState()
        val selectedDependentIds   by syncViewModel.selectedDependentIds.collectAsState()
        val dependentSymptomMarks  by syncViewModel.dependentSymptomMarks.collectAsState()
        val hasLinkedParents       by syncViewModel.hasLinkedParents.collectAsState()
        val isGuestSession         by syncViewModel.isGuestSession.collectAsState()
        val remoteOwnSymptomMarks  by syncViewModel.remoteOwnSymptomMarks.collectAsState()
        val remoteOwnMedEntries    by syncViewModel.remoteOwnMedicationEntries.collectAsState()
        val remoteOwnMedRecords    by syncViewModel.remoteOwnMedicationRecords.collectAsState()
        val childrenMedEntries     by syncViewModel.childrenMedicationEntries.collectAsState()
        val childrenMedRecords     by syncViewModel.childrenMedicationRecords.collectAsState()
        val remoteOwnDiaryEntries  by syncViewModel.remoteOwnDiaryEntries.collectAsState()
        val remoteOwnDiaryDetails  by syncViewModel.remoteOwnDiaryDetails.collectAsState()
        val childrenDiaryDetails   by syncViewModel.childrenDiaryDetails.collectAsState()

        val childMarks       = selectedChildUids.flatMap { uid -> childrenSymptomMarks[uid] ?: emptyList() }
        val childDataEntries = selectedChildUids.flatMap { uid -> childrenDiaryEntries[uid] ?: emptyList() }
        val childAllergensByDate = selectedChildUids
            .flatMap { uid -> childrenDiaryDetails[uid] ?: emptyList() }
            .flatMap { detail ->
                detail.allergens.map { allergen ->
                    detail.entry.date to AllergenEvent(allergen.name, allergen.severity)
                }
            }
            .groupBy({ it.first }, { it.second })
        val depMarks         = selectedDependentIds.flatMap { id -> dependentSymptomMarks[id] ?: emptyList() }
        val allExternalMarks = childMarks + depMarks

        val effectiveChildDataEntries = if (hasLinkedParents || isGuestSession)
            childDataEntries + remoteOwnDiaryEntries
        else
            childDataEntries
        val ownRemoteAllergensByDate = if (hasLinkedParents || isGuestSession) {
            remoteOwnDiaryDetails
                .flatMap { detail ->
                    detail.allergens.map { allergen ->
                        detail.entry.date to AllergenEvent(allergen.name, allergen.severity)
                    }
                }
                .groupBy({ it.first }, { it.second })
        } else {
            emptyMap()
        }

        dataViewModel?.setExternalSymptomData(allExternalMarks, effectiveChildDataEntries, childAllergensByDate)
        dataViewModel?.setShowOwnData(showOwnData)

        if (hasLinkedParents || isGuestSession) {
            dataViewModel?.setOwnRemoteData(
                remoteOwnSymptomMarks,
                remoteOwnMedEntries,
                remoteOwnMedRecords,
                ownRemoteAllergensByDate
            )
        }

        if (selectedChildUids.isNotEmpty()) {
            val extMedEntries = selectedChildUids.flatMap { uid -> childrenMedEntries[uid] ?: emptyList() }
            val extMedRecords = selectedChildUids.flatMap { uid -> childrenMedRecords[uid] ?: emptyList() }
            dataViewModel?.setExternalMedicationData(extMedEntries, extMedRecords)
        } else {
            dataViewModel?.setExternalMedicationData(emptyList(), emptyList())
        }

        val sharedStartDate by syncViewModel.sharedStartDate.collectAsState()
        val sharedEndDate   by syncViewModel.sharedEndDate.collectAsState()
        LaunchedEffect(sharedStartDate, sharedEndDate) {
            val start = sharedStartDate
            val end   = sharedEndDate
            if (start != null && end != null) {
                dataViewModel?.setDateRange(start, end)
            }
        }
    }

    val isLandscape    = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isActualTablet = rememberIsActualTablet()
    val lang = LocalAppLanguage.current

    var headerExpanded by rememberSaveable { mutableStateOf(true) }

    @Composable
    fun HeaderContextSummary(modifier: Modifier = Modifier) {
        if (syncViewModel == null) {
            Spacer(modifier = modifier)
            return
        }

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
            modifier = modifier,
            onExpandControls = { headerExpanded = true }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {

        if (isLandscape && !isActualTablet) {
            Row(
                modifier          = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text      = AppStrings.get("analysis.title", lang),
                    style     = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                HeaderContextSummary(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                )
                IconButton(onClick = { headerExpanded = !headerExpanded }) {
                    Icon(
                        imageVector        = if (headerExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (headerExpanded) AppStrings.get("analysis.collapse_header", lang)
                                             else AppStrings.get("analysis.expand_header", lang)
                    )
                }
            }
        } else {
            TopAppBar(
                title = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text       = AppStrings.get("analysis.title", lang),
                            style      = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        HeaderContextSummary(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 8.dp)
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { headerExpanded = !headerExpanded }) {
                        Icon(
                            imageVector        = if (headerExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (headerExpanded) AppStrings.get("analysis.collapse_header", lang)
                                                 else AppStrings.get("analysis.expand_header", lang)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }

        AnimatedVisibility(
            visible = headerExpanded,
            enter   = expandVertically() + fadeIn(),
            exit    = shrinkVertically() + fadeOut()
        ) {
            if (syncViewModel != null) {
                ChildFilterBar(syncViewModel = syncViewModel, showOwnChip = true)
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            if (dataViewModel != null) {
                AnalysisDataContent(
                    viewModel     = dataViewModel,
                    syncViewModel = syncViewModel,
                    headerExpanded = headerExpanded
                )
            } else {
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
        }
    }
}
