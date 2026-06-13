package ee.nano

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocalFlorist
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        super.onCreate(savedInstanceState)
        setContent {
            OieTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color    = MaterialTheme.colorScheme.background
                ) {
                    AppRoot()
                }
            }
        }
    }
}

enum class WindowSizeClass { COMPACT, MEDIUM, EXPANDED }

@Composable
fun rememberWindowSizeClass(): WindowSizeClass {
    val config  = LocalConfiguration.current
    val widthDp = config.screenWidthDp
    return when {
        widthDp >= 840 -> WindowSizeClass.EXPANDED
        widthDp >= 600 -> WindowSizeClass.MEDIUM
        else           -> WindowSizeClass.COMPACT
    }
}

@Composable
fun rememberIsActualTablet(): Boolean {
    val config    = LocalConfiguration.current
    val shortSide = minOf(config.screenWidthDp, config.screenHeightDp)
    return shortSide >= 600
}

@Composable
fun AppRoot() {
    val context      = LocalContext.current
    val profileStore = remember { UserProfileStore(context) }
    val setupDone    = profileStore.isSetupComplete()

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val notifPermissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { _ ->
        }
        LaunchedEffect(Unit) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                val db          = DiaryDatabase.getInstance(context)
                val hasReminders = db.diaryDao().getActiveMedicationEntries()
                    .any { it.reminderEnabled }
                if (hasReminders) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    AppShell(forceOieTab = !setupDone)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppShell(forceOieTab: Boolean = false) {
    val oieVm:      OieViewModel         = viewModel()
    val calendarVm:    CalendarViewModel       = viewModel()
    val analysisDataVm: AnalysisDataViewModel  = viewModel()
    val syncVm:        SyncViewModel           = viewModel()
    val authVm:        AuthViewModel           = viewModel()

    val authState      by authVm.authState.collectAsState()
    val isGuestSession by syncVm.isGuestSession.collectAsState()

    LaunchedEffect(authState) {
        when (val state = authState) {
            is AuthViewModel.AuthState.SignedIn -> {
                if (state.uid != "offline") {
                    if (isGuestSession) {
                        syncVm.onGuestSignInComplete(state.uid)
                    } else {
                        syncVm.onGoogleSignInComplete(state.uid)
                    }
                }
            }
            is AuthViewModel.AuthState.RestoringSession -> {
                syncVm.signOutAndRestoreSession()
                authVm.finalizeSignOut()
            }
            else -> {}
        }
    }

    LaunchedEffect(Unit) {
        syncVm.authSignOutRequest.collect {
            authVm.onSignOutCompleted()
        }
    }

    LaunchedEffect(isGuestSession) {
        oieVm.setGuestMode(isGuestSession)
        calendarVm.setGuestMode(isGuestSession)
        analysisDataVm.setGuestMode(isGuestSession)
    }

    val context      = LocalContext.current
    val profileStore = remember { UserProfileStore(context) }
    val profile      by syncVm.profile.collectAsState()

    var currentLanguage by remember { mutableStateOf(profileStore.getLanguage()) }

    val (initialSectionName, initialSubTabName) = remember {
        if (forceOieTab) {
            NavSection.OIE.name to DiarySubTab.SYMPTOM.name
        } else {
            when (profile.resolvedDefaultTab) {
                UserProfile.DEFAULT_TAB_ALLERGY -> NavSection.DIARY.name  to DiarySubTab.ALLERGY.name
                UserProfile.DEFAULT_TAB_OIE  -> NavSection.OIE.name to DiarySubTab.SYMPTOM.name
                else                            -> NavSection.DIARY.name  to DiarySubTab.SYMPTOM.name
            }
        }
    }

    var activeSectionName by rememberSaveable { mutableStateOf(initialSectionName) }
    var diarySubTabName   by rememberSaveable { mutableStateOf(initialSubTabName) }
    var showEditProfile   by rememberSaveable { mutableStateOf(false) }

    val activeSection = NavSection.valueOf(activeSectionName)
    val diarySubTab   = DiarySubTab.valueOf(diarySubTabName)
    val isLandscape      = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isActualTablet    = rememberIsActualTablet()
    val isTabletLandscape = isLandscape && isActualTablet

    if (showEditProfile) {
        BackHandler { showEditProfile = false }
        val currentProfile = profileStore.get()
        val setupComplete  = currentProfile.nickname.isNotBlank()
        SetupScreen(
            existingProfile = if (setupComplete) currentProfile else null,
            onCancel        = if (setupComplete) { { showEditProfile = false } } else null
        ) { updated ->
            profileStore.save(updated)
            showEditProfile = false
        }
        return
    }

    CompositionLocalProvider(LocalAppLanguage provides currentLanguage) {
        val lang = LocalAppLanguage.current
        if (isTabletLandscape) {
            Scaffold { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavigationRail {
                        Spacer(Modifier.weight(1f))
                        NavSection.values().forEach { section ->
                            val selected = section == activeSection
                            val (filled, outlined) = navIcons(section)
                            NavigationRailItem(
                                selected = selected,
                                onClick  = { activeSectionName = section.name },
                                icon     = {
                                    Icon(
                                        imageVector        = if (selected) filled else outlined,
                                        contentDescription = section.label(lang)
                                    )
                                },
                                label = { Text(section.label(lang), style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (activeSection) {
                            NavSection.OIE   -> OieSectionContent(oieVm, syncVm)
                            NavSection.DIARY    -> CalendarSectionContent(
                                viewModel     = calendarVm,
                                syncViewModel = syncVm,
                                initialSubTab = diarySubTab
                            )
                            NavSection.ANALYSIS -> CorrelationSectionContent(syncVm, analysisDataVm)
                            NavSection.SETTINGS -> SettingsSectionContent(
                                syncViewModel       = syncVm,
                                authViewModel       = authVm,
                                onEditProfile       = { showEditProfile = true },
                                onLanguageChanged   = { lang ->
                                    currentLanguage = lang
                                    profileStore.setLanguage(lang)
                                },
                                onDefaultTabChanged = { newTab ->
                                    val (_, subTab) = when (newTab) {
                                        UserProfile.DEFAULT_TAB_ALLERGY -> NavSection.DIARY  to DiarySubTab.ALLERGY
                                        UserProfile.DEFAULT_TAB_OIE  -> NavSection.OIE to DiarySubTab.SYMPTOM
                                        else                            -> NavSection.DIARY  to DiarySubTab.SYMPTOM
                                    }
                                    diarySubTabName = subTab.name
                                }
                            )
                        }
                    }
                }
            }
        } else {
            Scaffold(
                bottomBar = {
                    NavigationBar(modifier = if (isLandscape) Modifier.height(40.dp) else Modifier) {
                        NavSection.values().forEach { section ->
                            val selected = section == activeSection
                            val (filled, outlined) = navIcons(section)
                            NavigationBarItem(
                                selected = selected,
                                onClick  = { activeSectionName = section.name },
                                icon     = {
                                    Icon(
                                        imageVector        = if (selected) filled else outlined,
                                        contentDescription = section.label(lang)
                                    )
                                },
                                label = if (!isLandscape) { { Text(section.label(lang), style = MaterialTheme.typography.labelSmall) } } else null
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)) {
                    when (activeSection) {
                        NavSection.OIE   -> OieSectionContent(oieVm, syncVm)
                        NavSection.DIARY    -> CalendarSectionContent(
                            viewModel     = calendarVm,
                            syncViewModel = syncVm,
                            initialSubTab = diarySubTab
                        )
                        NavSection.ANALYSIS -> CorrelationSectionContent(syncVm, analysisDataVm)
                        NavSection.SETTINGS -> SettingsSectionContent(
                            syncViewModel       = syncVm,
                            authViewModel       = authVm,
                            onEditProfile       = { showEditProfile = true },
                            onLanguageChanged   = { lang ->
                                currentLanguage = lang
                                profileStore.setLanguage(lang)
                            },
                            onDefaultTabChanged = { newTab ->
                                val (_, subTab) = when (newTab) {
                                    UserProfile.DEFAULT_TAB_ALLERGY -> NavSection.DIARY  to DiarySubTab.ALLERGY
                                    UserProfile.DEFAULT_TAB_OIE  -> NavSection.OIE to DiarySubTab.SYMPTOM
                                    else                            -> NavSection.DIARY  to DiarySubTab.SYMPTOM
                                }
                                diarySubTabName = subTab.name
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun navIcons(section: NavSection): Pair<ImageVector, ImageVector> = when (section) {
    NavSection.OIE   -> Icons.Filled.LocalFlorist  to Icons.Outlined.LocalFlorist
    NavSection.DIARY    -> Icons.Filled.CalendarMonth to Icons.Outlined.CalendarMonth
    NavSection.ANALYSIS -> Icons.Filled.AutoGraph     to Icons.Outlined.AutoGraph
    NavSection.SETTINGS -> Icons.Filled.Settings      to Icons.Outlined.Settings
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OieSectionContent(viewModel: OieViewModel, syncViewModel: SyncViewModel) {

    val lang = LocalAppLanguage.current

    val uiState              by viewModel.uiState.collectAsState()
    val selectedPreset       by viewModel.selectedPreset.collectAsState()
    val activeTab            by viewModel.activeTab.collectAsState()
    val showSymptoms         by viewModel.showSymptoms.collectAsState()
    val symptomMarked        by viewModel.symptomMarkedDates.collectAsState()
    val showMedications      by viewModel.showMedications.collectAsState()
    val medicationPeriods    by viewModel.medicationPeriods.collectAsState()
    val selectedStation      by viewModel.selectedStation.collectAsState()
    val useCustomRange       by viewModel.useCustomRange.collectAsState()
    val customStartDate      by viewModel.customStartDate.collectAsState()
    val customEndDate        by viewModel.customEndDate.collectAsState()
    val selectedChildUids    by syncViewModel.selectedChildUids.collectAsState()
    val childrenSymptomMarks by syncViewModel.childrenSymptomMarks.collectAsState()
    val linkedChildren       by syncViewModel.linkedChildren.collectAsState()
    val dependents           by syncViewModel.dependents.collectAsState()
    val selectedDepIds       by syncViewModel.selectedDependentIds.collectAsState()
    val showOwnData          by syncViewModel.showOwnData.collectAsState()
    val hasLinkedParents     by syncViewModel.hasLinkedParents.collectAsState()
    val remoteOwnSymptomMarks by syncViewModel.remoteOwnSymptomMarks.collectAsState()
    val remoteOwnMedEntries  by syncViewModel.remoteOwnMedicationEntries.collectAsState()
    val remoteOwnMedRecords  by syncViewModel.remoteOwnMedicationRecords.collectAsState()
    val allMedicationRecords by viewModel.allMedicationRecords.collectAsState()
    val childrenMedEntries   by syncViewModel.childrenMedicationEntries.collectAsState()
    val childrenMedRecords   by syncViewModel.childrenMedicationRecords.collectAsState()
    val ownProfile           by syncViewModel.profile.collectAsState()

    val isLandscape      = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val selectedChildUid = selectedChildUids.firstOrNull()

    val remoteOwnDates: Set<String> = if (hasLinkedParents && selectedChildUid == null && showOwnData) {
        remoteOwnSymptomMarks.map { it.date }.toSet()
    } else emptySet()

    val effectiveMedicationPeriods: List<MedicationPeriodDisplay> = when {
        selectedChildUid != null -> {
            val childEntries = childrenMedEntries[selectedChildUid] ?: emptyList()
            val childRecords = (childrenMedRecords[selectedChildUid] ?: emptyList()).associateBy { it.id }
            childEntries.mapNotNull { entry ->
                val record = childRecords[entry.medicationId] ?: return@mapNotNull null
                MedicationPeriodDisplay(
                    medicationName = record.name,
                    category       = record.category,
                    startDate      = entry.startDate,
                    endDate        = entry.endDate,
                    status         = entry.status
                )
            }
        }
        !showOwnData -> emptyList()
        hasLinkedParents -> {
            val localKeys   = medicationPeriods.map { it.startDate to it.medicationName }.toSet()
            val recordsById = (allMedicationRecords + remoteOwnMedRecords).associateBy { it.id }
            val extraPeriods = remoteOwnMedEntries.mapNotNull { entry ->
                val record = recordsById[entry.medicationId] ?: return@mapNotNull null
                if ((entry.startDate to record.name) in localKeys) return@mapNotNull null
                MedicationPeriodDisplay(
                    medicationName = record.name,
                    category       = record.category,
                    startDate      = entry.startDate,
                    endDate        = entry.endDate,
                    status         = entry.status
                )
            }
            medicationPeriods + extraPeriods
        }
        else -> medicationPeriods
    }

    val effectiveMarkedDates: Set<String> = when {
        !showSymptoms            -> emptySet()
        selectedChildUid != null -> childrenSymptomMarks[selectedChildUid]
                                        ?.map { it.date }?.toSet() ?: emptySet()
        !showOwnData             -> emptySet()
        else                     -> symptomMarked + remoteOwnDates
    }

    var showStartDatePicker by remember { mutableStateOf(false) }
    var showEndDatePicker   by remember { mutableStateOf(false) }

    var filtersExpanded  by rememberSaveable { mutableStateOf(true) }
    var headerExpanded   by rememberSaveable { mutableStateOf(true) }

    val effectiveStartIso: String = if (useCustomRange && customStartDate != null) {
        customStartDate!!
    } else {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -selectedPreset.days)
        "%04d-%02d-%02d".format(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }
    val effectiveEndIso: String = if (useCustomRange && customEndDate != null) {
        customEndDate!!
    } else {
        val cal = Calendar.getInstance()
        "%04d-%02d-%02d".format(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }

    LaunchedEffect(effectiveStartIso, effectiveEndIso) {
        syncViewModel.setSharedDateRange(effectiveStartIso, effectiveEndIso)
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Column(modifier = Modifier
        .fillMaxSize()
        .nestedScroll(scrollBehavior.nestedScrollConnection)) {

        if (isLandscape) {
            Row(
                modifier              = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(AppStrings.get("oie.title", lang), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row {
                    IconButton(onClick = { viewModel.fetchOieData() }) {
                        Icon(Icons.Default.Refresh, contentDescription = AppStrings.get("oie.refresh", lang))
                    }
                    IconButton(onClick = { headerExpanded = !headerExpanded }) {
                        Icon(
                            imageVector        = if (headerExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (headerExpanded) AppStrings.get("oie.collapse_header", lang)
                                                 else AppStrings.get("oie.expand_header", lang)
                        )
                    }
                }
            }
        } else {
            TopAppBar(
                title  = { Text(AppStrings.get("oie.title", lang), fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { viewModel.fetchOieData() }) {
                        Icon(Icons.Default.Refresh, contentDescription = AppStrings.get("oie.refresh", lang))
                    }
                    IconButton(onClick = { headerExpanded = !headerExpanded }) {
                        Icon(
                            imageVector        = if (headerExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (headerExpanded) AppStrings.get("oie.collapse_header", lang)
                                                 else AppStrings.get("oie.expand_header", lang)
                        )
                    }
                },
                colors = TopAppBarDefaults.smallTopAppBarColors(
                    containerColor         = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                scrollBehavior = scrollBehavior
            )
        }

        val filterSummary = if (useCustomRange) {
            "${isoToShortDisplay(effectiveStartIso)} – ${isoToShortDisplay(effectiveEndIso)}  •  ${selectedStation.name(lang)}"
        } else {
            "${selectedPreset.label(lang)}  •  ${selectedStation.name(lang)}"
        }
        val hasUserChips = linkedChildren.isNotEmpty() || dependents.isNotEmpty()

        AnimatedVisibility(
            visible = headerExpanded,
            enter   = expandVertically() + fadeIn(),
            exit    = shrinkVertically() + fadeOut()
        ) { Column {
        if (isLandscape) {
            Row(
                modifier          = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                InputChip(
                    selected    = filtersExpanded,
                    onClick     = { filtersExpanded = !filtersExpanded },
                    label       = {
                        Text(
                            text     = filterSummary,
                            style    = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon  = {
                        Icon(Icons.Filled.Tune, null, Modifier.size(14.dp))
                    },
                    trailingIcon = {
                        Icon(
                            imageVector        = if (filtersExpanded) Icons.Filled.ExpandLess
                                                 else Icons.Filled.ExpandMore,
                            contentDescription = if (filtersExpanded) AppStrings.get("oie.hide_filters", lang)
                                                 else AppStrings.get("oie.show_filters", lang),
                            modifier           = Modifier.size(14.dp)
                        )
                    }
                )
            }
            AnimatedVisibility(
                visible = filtersExpanded,
                enter   = expandVertically() + fadeIn(),
                exit    = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    DateRangePreset.values().forEach { preset ->
                        FilterChip(
                            selected = !useCustomRange && preset == selectedPreset,
                            onClick  = { viewModel.selectPreset(preset) },
                            label    = {
                                Text(
                                    text       = preset.label(lang),
                                    style      = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (!useCustomRange && preset == selectedPreset) FontWeight.Bold
                                                 else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .height(24.dp)
                            .width(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                    InputChip(
                        selected    = useCustomRange,
                        onClick     = { showStartDatePicker = true },
                        label       = {
                            Text(
                                text  = isoToShortDisplay(effectiveStartIso),
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector        = Icons.Filled.DateRange,
                                contentDescription = AppStrings.get("oie.start_date", lang),
                                modifier           = Modifier.size(14.dp)
                            )
                        }
                    )
                    InputChip(
                        selected    = useCustomRange,
                        onClick     = { showEndDatePicker = true },
                        label       = {
                            Text(
                                text  = isoToShortDisplay(effectiveEndIso),
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector        = Icons.Filled.DateRange,
                                contentDescription = AppStrings.get("oie.end_date", lang),
                                modifier           = Modifier.size(14.dp)
                            )
                        }
                    )
                    Box(
                        modifier = Modifier
                            .height(24.dp)
                            .width(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )

                    if (hasUserChips) {
                        val ownLabel   = "${ownProfile.avatar} ${ownProfile.nickname.ifBlank { AppStrings.get("oie.mine", lang) }}"
                        FilterChip(
                            selected = showOwnData,
                            onClick  = { syncViewModel.toggleOwnData() },
                            label    = { Text(ownLabel, style = MaterialTheme.typography.labelMedium) },
                            colors   = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer,
                                containerColor         = MaterialTheme.colorScheme.surfaceVariant,
                                labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                        linkedChildren.forEach { child ->
                            FilterChip(
                                selected = child.uid in selectedChildUids,
                                onClick  = { syncViewModel.toggleChildSelection(child.uid) },
                                label    = {
                                    Text(
                                        "${child.avatar} ${child.nickname}",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors   = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = child.color.copy(alpha = 0.20f),
                                    selectedLabelColor     = child.color,
                                    containerColor         = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                        dependents.forEach { dep ->
                            FilterChip(
                                selected = dep.id in selectedDepIds,
                                onClick  = { syncViewModel.toggleDependentSelection(dep.id) },
                                label    = {
                                    Text(
                                        "${dep.avatar} ${dep.nickname}",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors   = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = dep.color.copy(alpha = 0.20f),
                                    selectedLabelColor     = dep.color,
                                    containerColor         = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.40f),
                                    labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                        Box(
                            modifier = Modifier
                                .height(24.dp)
                                .width(1.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant)
                        )
                    }

                    FilterChip(
                        selected = showSymptoms,
                        onClick  = { viewModel.toggleShowSymptoms() },
                        label    = { Text(AppStrings.get("oie.symptoms", lang), style = MaterialTheme.typography.labelMedium) },
                        colors   = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor     = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    )
                    FilterChip(
                        selected = showMedications,
                        onClick  = { viewModel.toggleShowMedications() },
                        label    = { Text(AppStrings.get("oie.medications", lang), style = MaterialTheme.typography.labelMedium) },
                        colors   = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MedicationBlue.copy(alpha = 0.18f),
                            selectedLabelColor     = MedicationBlue
                        )
                    )
                    OieStation.entries.forEach { station ->
                        FilterChip(
                            selected = station == selectedStation,
                            onClick  = { viewModel.setStation(station) },
                            label    = { Text(station.name(lang), style = MaterialTheme.typography.labelMedium) },
                            colors   = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
            }
        } else {
            if (hasUserChips) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    InputChip(
                        selected    = filtersExpanded,
                        onClick     = { filtersExpanded = !filtersExpanded },
                        label       = {
                            Text(
                                text     = filterSummary,
                                style    = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon  = {
                            Icon(Icons.Filled.Tune, null, Modifier.size(14.dp))
                        },
                        trailingIcon = {
                             Icon(
                                 imageVector        = if (filtersExpanded) Icons.Filled.ExpandLess
                                                      else Icons.Filled.ExpandMore,
                                 contentDescription = if (filtersExpanded) AppStrings.get("oie.hide_filters", lang)
                                                      else AppStrings.get("oie.show_filters", lang),
                                 modifier           = Modifier.size(14.dp)
                             )
                         }
                     )
                     val ownLabel   = "${ownProfile.avatar} ${ownProfile.nickname.ifBlank { AppStrings.get("oie.mine", lang) }}"
                    FilterChip(
                        selected = showOwnData,
                        onClick  = { syncViewModel.toggleOwnData() },
                        label    = { Text(ownLabel, style = MaterialTheme.typography.labelMedium) },
                        colors   = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer,
                            containerColor         = MaterialTheme.colorScheme.surfaceVariant,
                            labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                    linkedChildren.forEach { child ->
                        FilterChip(
                            selected = child.uid in selectedChildUids,
                            onClick  = { syncViewModel.toggleChildSelection(child.uid) },
                            label    = {
                                Text(
                                    "${child.avatar} ${child.nickname}",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            colors   = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = child.color.copy(alpha = 0.20f),
                                selectedLabelColor     = child.color,
                                containerColor         = MaterialTheme.colorScheme.surfaceVariant,
                                labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                    dependents.forEach { dep ->
                        FilterChip(
                            selected = dep.id in selectedDepIds,
                            onClick  = { syncViewModel.toggleDependentSelection(dep.id) },
                            label    = {
                                Text(
                                    "${dep.avatar} ${dep.nickname}",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            colors   = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = dep.color.copy(alpha = 0.20f),
                                selectedLabelColor     = dep.color,
                                containerColor         = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.40f),
                                labelColor             = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            } else {
                Row(
                    modifier          = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InputChip(
                        selected    = filtersExpanded,
                        onClick     = { filtersExpanded = !filtersExpanded },
                        label       = {
                            Text(
                                text     = filterSummary,
                                style    = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon  = {
                            Icon(Icons.Filled.Tune, null, Modifier.size(14.dp))
                        },
                        trailingIcon = {
                             Icon(
                                 imageVector        = if (filtersExpanded) Icons.Filled.ExpandLess
                                                      else Icons.Filled.ExpandMore,
                                 contentDescription = if (filtersExpanded) AppStrings.get("oie.hide_filters", lang)
                                                      else AppStrings.get("oie.show_filters", lang),
                                 modifier           = Modifier.size(14.dp)
                             )
                         }
                     )
                 }
             }
            AnimatedVisibility(
                visible = filtersExpanded,
                enter   = expandVertically() + fadeIn(),
                exit    = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    DateRangePreset.values().forEach { preset ->
                        FilterChip(
                            selected = !useCustomRange && preset == selectedPreset,
                            onClick  = { viewModel.selectPreset(preset) },
                            label    = {
                                Text(
                                    text       = preset.label(lang),
                                    style      = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (!useCustomRange && preset == selectedPreset) FontWeight.Bold
                                                 else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .height(24.dp)
                            .width(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                    InputChip(
                        selected    = useCustomRange,
                        onClick     = { showStartDatePicker = true },
                        label       = {
                            Text(
                                text  = isoToShortDisplay(effectiveStartIso),
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector        = Icons.Filled.DateRange,
                                contentDescription = AppStrings.get("oie.start_date", lang),
                                modifier           = Modifier.size(14.dp)
                            )
                        }
                    )
                    InputChip(
                        selected    = useCustomRange,
                        onClick     = { showEndDatePicker = true },
                        label       = {
                            Text(
                                text  = isoToShortDisplay(effectiveEndIso),
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector        = Icons.Filled.DateRange,
                                contentDescription = AppStrings.get("oie.end_date", lang),
                                modifier           = Modifier.size(14.dp)
                            )
                        }
                    )
                    Box(
                        modifier = Modifier
                            .height(24.dp)
                            .width(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                    FilterChip(
                        selected = showSymptoms,
                        onClick  = { viewModel.toggleShowSymptoms() },
                        label    = { Text(AppStrings.get("oie.symptoms", lang), style = MaterialTheme.typography.labelMedium) },
                        colors   = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor     = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    )
                    FilterChip(
                        selected = showMedications,
                        onClick  = { viewModel.toggleShowMedications() },
                        label    = { Text(AppStrings.get("oie.medications", lang), style = MaterialTheme.typography.labelMedium) },
                        colors   = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MedicationBlue.copy(alpha = 0.18f),
                            selectedLabelColor     = MedicationBlue
                        )
                    )
                    OieStation.entries.forEach { station ->
                        FilterChip(
                            selected = station == selectedStation,
                            onClick  = { viewModel.setStation(station) },
                            label    = { Text(station.name(lang), style = MaterialTheme.typography.labelMedium) },
                            colors   = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
            }
        }

        if (showStartDatePicker) {
            DateInputDialog(
                title      = AppStrings.get("oie.start_date", lang),
                initialIso = effectiveStartIso,
                lang       = lang,
                onConfirm  = { newStart ->
                    viewModel.setCustomDateRange(newStart, effectiveEndIso)
                },
                onDismiss  = { showStartDatePicker = false }
            )
        }
        if (showEndDatePicker) {
            DateInputDialog(
                title      = AppStrings.get("oie.end_date", lang),
                initialIso = effectiveEndIso,
                lang       = lang,
                onConfirm  = { newEnd ->
                    viewModel.setCustomDateRange(effectiveStartIso, newEnd)
                },
                onDismiss  = { showEndDatePicker = false }
            )
        }

        val tabs = ActiveTab.values()
        TabRow(
            selectedTabIndex = tabs.indexOf(activeTab),
            containerColor   = MaterialTheme.colorScheme.surface
        ) {
            tabs.forEach { tab ->
                Tab(
                    selected = tab == activeTab,
                    onClick  = { viewModel.setTab(tab) },
                    modifier = if (isLandscape) Modifier.height(32.dp) else Modifier,
                    text     = { Text(tab.label(lang), style = MaterialTheme.typography.labelLarge) }
                )
            }
        }

        } }

        Box(modifier = Modifier.weight(1f)) {
            when (val state = uiState) {
                is OieUiState.Loading -> LoadingState()
                is OieUiState.Error   -> ErrorState(state.message) { viewModel.fetchOieData() }
                is OieUiState.Success -> when (activeTab) {
                    ActiveTab.CURRENT -> CurrentTab(
                        state             = state,
                        selectedPreset    = selectedPreset,
                        markedDates       = effectiveMarkedDates,
                        medicationPeriods = if (showMedications) effectiveMedicationPeriods else emptyList(),
                        station           = selectedStation
                    )
                        measurements      = state.measurements,
                        markedDates       = effectiveMarkedDates,
                        medicationPeriods = if (showMedications) effectiveMedicationPeriods else emptyList()
                    )
                }
            }
        }
    }
}

@Composable
fun CurrentTab(
    state:             OieUiState.Success,
    selectedPreset:    DateRangePreset,
    markedDates:       Set<String>   = emptySet(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    station:           OieStation = OieStation.DEFAULT
) {
    LazyColumn(
        modifier            = Modifier.fillMaxSize(),
        contentPadding      = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SeasonBanner(station = station) }
        item { PeriodStatsCard(stats = state.stats, preset = selectedPreset) }

        items(state.sortedIndicatorIds, key = { it }) { indicatorId ->
            val latest = state.measurements
                .filter { it.indicator == indicatorId }
                .maxByOrNull { it.measured }
            if (latest != null) {
                OieCard(
                    measurement       = latest,
                    stats             = state.stats[indicatorId],
                    markedDates       = markedDates,
                    medicationPeriods = medicationPeriods
                )
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
fun LoadingState() {
    val lang = LocalAppLanguage.current
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CircularProgressIndicator(
                modifier    = Modifier.size(52.dp),
                color       = MaterialTheme.colorScheme.primary,
                strokeWidth = 4.dp
            )
            Text(
                text  = AppStrings.get("loading", lang),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit) {
    val lang = LocalAppLanguage.current
    Box(
        modifier         = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("⚠️", fontSize = 48.sp)
            Text(
                text       = AppStrings.get("error.title", lang),
                style      = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign  = TextAlign.Center
            )
            Text(
                text      = message,
                style     = MaterialTheme.typography.bodySmall,
                color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Button(onClick = onRetry) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(AppStrings.get("error.retry", lang))
            }
        }
    }
}

@Composable
fun SeasonBanner(station: OieStation = OieStation.DEFAULT) {
    val lang = LocalAppLanguage.current
    val unit = AppStrings.get("season.unit", lang)
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { uriHandler.openUri("https://ohuseire.ee") },
        shape    = MaterialTheme.shapes.large,
        colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        val vPad = if (isLandscape) 10.dp else 16.dp

        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = vPad),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier              = Modifier.weight(1f),
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("🌸", fontSize = 28.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text       = AppStrings.get("season.title", lang),
                            style      = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color      = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text  = "Ohuseire.ee  •  ${station.name(lang)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OhusereSeverityLegendItem(OieSeverity.LOW,      "${OieSeverity.LOW.label(lang)} (< 10 $unit)")
                    OhusereSeverityLegendItem(OieSeverity.MODERATE, "${OieSeverity.MODERATE.label(lang)} (10–100 $unit)")
                    OhusereSeverityLegendItem(OieSeverity.HIGH,     "${OieSeverity.HIGH.label(lang)} (> 100 $unit)")
                }
            }
        } else {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = vPad)) {
                Row(
                    verticalAlignment     = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("🌸", fontSize = 36.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text       = AppStrings.get("season.title", lang),
                            style      = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color      = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text  = "Ohuseire.ee  •  ${station.name(lang)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                        )
                        Text(
                            text  = AppStrings.get("oie.data_source", lang),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.55f)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OhusereSeverityLegendItem(OieSeverity.LOW,      "${OieSeverity.LOW.label(lang)} (< 10 $unit)")
                    OhusereSeverityLegendItem(OieSeverity.MODERATE, "${OieSeverity.MODERATE.label(lang)} (10–100 $unit)")
                    OhusereSeverityLegendItem(OieSeverity.HIGH,     "${OieSeverity.HIGH.label(lang)} (> 100 $unit)")
                }
            }
        }
    }
}

@Composable
private fun OhusereSeverityLegendItem(severity: OieSeverity, label: String) {
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        OhuseireOieLevelBadge(severity = severity, sizeDp = 18)
        Text(
            text  = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.80f)
        )
    }
}

@Composable
fun OieCard(
    measurement:       OieMeasurement,
    stats:             OieStats? = null,
    markedDates:       Set<String>  = emptySet(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList()
) {
    val lang      = LocalAppLanguage.current
    val indicator = OieIndicator.fromId(measurement.indicator)
    val severity  = OieSeverity.fromValue(measurement.value)
    val timeLabel = formatMeasuredTime(measurement.measured)

    var descriptionExpanded by remember { mutableStateOf(false) }

    Card(
        modifier  = Modifier.fillMaxWidth(),
        shape     = MaterialTheme.shapes.large,
        colors    = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {

            Row(
                modifier              = Modifier.fillMaxWidth(),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment    = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(indicator?.icon ?: "🌿", fontSize = 22.sp)
                    Text(
                        text       = indicator?.displayName(lang) ?: "${measurement.indicator}",
                        style      = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (indicator != null) {
                        IconButton(
                            onClick  = { descriptionExpanded = !descriptionExpanded },
                            modifier = Modifier.size(20.dp)
                        ) {
                            Icon(
                                imageVector        = Icons.Outlined.Info,
                                contentDescription = if (descriptionExpanded) AppStrings.get("oie.collapse_header", lang)
                                                     else AppStrings.get("oie.expand_header", lang),
                                tint               = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                                modifier           = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment    = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (stats != null) TrendArrow(stats.trend)
                    SeverityBadge(severity)
                }
            }

            AnimatedVisibility(
                visible = descriptionExpanded,
                enter   = expandVertically() + fadeIn(),
                exit    = shrinkVertically() + fadeOut()
            ) {
                Text(
                    text     = indicator?.description(lang) ?: "",
                    style    = MaterialTheme.typography.bodySmall,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                verticalAlignment     = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text       = measurement.value,
                    style      = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color      = severity.color,
                    lineHeight = 40.sp
                )
                Text(
                    text     = AppStrings.get("season.unit", lang),
                    style    = MaterialTheme.typography.bodyMedium,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    modifier = Modifier.padding(bottom = 5.dp)
                )
            }

            Spacer(Modifier.height(10.dp))
            SeverityBar(severity)

            if (stats != null && stats.totalReadings > 1) {
                val unit = AppStrings.get("season.unit", lang)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    StatLabel(AppStrings.get("stats.avg", lang), "%.1f $unit".format(stats.avgValue))
                    StatLabel(AppStrings.get("stats.peak", lang), "${stats.maxValue.toInt()} $unit  •  ${stats.peakDate}")
                }
            }

            if (stats != null && stats.dataPoints.size >= 2) {
                Spacer(Modifier.height(12.dp))
                OieSparkline(
                    dataPoints           = stats.dataPoints,
                    lineColor            = severity.color,
                    markedDates          = markedDates,
                    medicationPeriods    = medicationPeriods,
                    useSeverityColoring  = true,
                    modifier             = Modifier.fillMaxWidth().height(52.dp)
                )
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text  = timeLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            )
        }
    }
}

@Composable
fun TrendArrow(trend: OieTrend) {
    val (symbol, color) = when (trend) {
        OieTrend.UP     -> "↑" to SeverityHigh
        OieTrend.DOWN   -> "↓" to SeverityLow
        OieTrend.STABLE -> "→" to SeverityNone
    }
    Text(symbol, fontSize = 16.sp, color = color, fontWeight = FontWeight.Bold)
}

@Composable
private fun StatLabel(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
        Text(value, style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f))
    }
}

@Composable
fun OhuseireOieLevelBadge(
    severity: OieSeverity,
    modifier: Modifier = Modifier,
    sizeDp:   Int      = 22
) {
    val (bgColor, icon) = when (severity) {
        OieSeverity.NONE,
        OieSeverity.LOW       -> OhuseireGreen  to Icons.Filled.ThumbUp
        OieSeverity.MODERATE  -> OhuseireYellow to null
        OieSeverity.HIGH,
        OieSeverity.VERY_HIGH -> OhuseireRed    to Icons.Filled.ThumbDown
    }
    Box(
        modifier         = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector        = icon,
                contentDescription = null,
                tint               = androidx.compose.ui.graphics.Color.White,
                modifier           = Modifier.size((sizeDp * 0.55f).dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size((sizeDp * 0.35f).dp)
                    .clip(CircleShape)
                    .background(androidx.compose.ui.graphics.Color.White)
            )
        }
    }
}

@Composable
fun SeverityBadge(severity: OieSeverity) {
    val lang = LocalAppLanguage.current
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        OhuseireOieLevelBadge(severity = severity, sizeDp = 20)
        Surface(
            shape    = RoundedCornerShape(50),
            color    = severity.color.copy(alpha = 0.13f),
            modifier = Modifier.wrapContentSize()
        ) {
            Text(
                text       = severity.label(lang),
                style      = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color      = severity.color,
                modifier   = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
fun SeverityBar(severity: OieSeverity) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(severity.fraction.coerceIn(0.02f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(severity.color)
        )
    }
}

private val inputFmt  = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
private val outputFmt = SimpleDateFormat("d. MMM yyyy, HH:mm", Locale("et", "EE"))

fun formatMeasuredTime(measured: String): String = try {
    val date = inputFmt.parse(measured)
    if (date != null) "Mõõdetud: ${outputFmt.format(date)}" else measured
} catch (_: Exception) { measured }

@Preview(showBackground = true)
@Composable
fun OieCardPreview() {
    val sampleStats = OieStats(
        indicatorId   = 48,
        maxValue      = 174f,
        avgValue      = 42.3f,
        peakDate      = "02.05.2026",
        totalReadings = 30,
        trend         = OieTrend.DOWN,
        dataPoints    = listOf(
            "2026-05-01" to 11f, "2026-05-02" to 174f, "2026-05-03" to 94f,
            "2026-05-04" to 9f,  "2026-05-05" to 41f,  "2026-05-06" to 25f,
            "2026-05-07" to 67f, "2026-05-08" to 102f, "2026-05-09" to 151f
        )
    )
    OieTheme {
        Column(
            modifier            = Modifier
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OieCard(
                OieMeasurement(null, "2026-05-15 01:00:00", "20", 23, 48),
                sampleStats
            )
            OieCard(
                OieMeasurement(null, "2026-05-15 06:00:00", "41", 23, 47)
            )
        }
    }
}
