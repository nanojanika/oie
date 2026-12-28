@file:OptIn(ExperimentalUuidApi::class)

package ee.nano.ui.analysis

import ee.nano.domain.model.MedicationChoice
import ee.nano.domain.model.PersonCourses
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.medicationChoiceOf
import ee.nano.domain.usecase.ObservePersonCoursesUseCase
import ee.nano.domain.model.MeasuredPollenFailure
import ee.nano.domain.enum.DateRangePreset
import ee.nano.util.AppLanguage
import ee.nano.util.AppLanguage.ET
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.HealthEvent
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.usecase.ExportInput
import ee.nano.domain.usecase.BuildPersonExportBlockUseCase
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation

import ee.nano.util.AppLog
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.analysis.AnalysisOrchestrator
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.ICsvFileWriter
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IPendingExportFileStore
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.usecase.GetMergedPollenDataUseCase
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.ListenerSettlement
import ee.nano.domain.sync.SyncAuthState
import ee.nano.sync.SyncReadinessSource
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.ui.common.targetUid
import ee.nano.util.IClock
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val TAG = "AnalysisDataViewModel"

internal const val EXPORT_EVENT_TTL_MS = 30_000L

internal const val KEY_PENDING_SAVE = "analysis.pendingSaveFileName"

internal const val KEY_ANALYSIS_HEADER = "analysis.headerExpanded"

data class AnalysisDataUiState(
    val isLoading: Boolean = false,
    val loadFailed: Boolean = false,
    val measurements: List<PollenMeasurement> = emptyList(),
    val measuredPollenFailure: MeasuredPollenFailure? = null,
    val selectedStation: PollenStation = PollenStation.DEFAULT,
    val selectedIndicatorIds: Set<Int> = PollenIndicator.entries.map { it.id }.toSet(),
    val startDate: String,
    val endDate: String,
    val showSymptoms: Boolean = true,
    val symptomMarkedDates: Set<String> = emptySet(),
    val symptomSeverityByDate: Map<String, Int> = emptyMap(),
    val healthEventsByDate: Map<String, HealthEvent> = emptyMap(),
    val zoomLevel: Float = 1.0f,
    val showMedications: Boolean = true,
    val medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    val showSumSeries: Boolean = true,
    val symptomIdsByDate: Map<String, List<Long>> = emptyMap(),
    val syncedSymptomRecords: List<SymptomRecord> = emptyList()
)

enum class CsvExportAction {
    SAVE,
    SHARE
}

data class CsvExportPayload(
    val csv: String,
    val fileName: String
)

sealed interface CsvExportEvent {
    sealed interface Ready : CsvExportEvent {
        val payload: CsvExportPayload
    }

    data class Save(override val payload: CsvExportPayload) : Ready
    data class Share(override val payload: CsvExportPayload, val contentUri: String) : Ready

    data object Failed : CsvExportEvent

    data object ShareFailed : CsvExportEvent
}

class AnalysisDataViewModel(
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val profileStore: IUserProfileRepository,
    private val clock: IClock,
    private val getMergedPollenData: GetMergedPollenDataUseCase,
    private val exportCsvUseCase: ExportCsvUseCase,
    private val buildPersonExportBlock: BuildPersonExportBlockUseCase,
    private val contextRepo: ISelectedContextRepository,
    observePersonCourses: ObservePersonCoursesUseCase,
    private val pendingExports: IPendingExportFileStore,
    private val csvFiles: ICsvFileWriter,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    syncAuth: SyncAuthState,
    listenerSettlement: ListenerSettlement,
    private val savedState: SavedStateHandle
) : ViewModel() {

    private var refetchedForMeasuredDay: String? = contextRepo.selectedContext.value.lastMeasuredDate

    fun refetchOnMeasuredDayChange(date: String?) {
        if (refetchedForMeasuredDay == date) return
        refetchedForMeasuredDay = date
        fetchData()
    }

    private var showOwnData: Boolean = contextRepo.selectedContext.value.activePerson == PersonTarget.Self

    fun setShowOwnData(show: Boolean) {
        if (show == showOwnData) return
        showOwnData = show
        fetchData()
    }

    private var activeTargetUid: String? = contextRepo.selectedContext.value.activePerson.targetUid()

    fun setActiveTargetUid(uid: String?) {
        if (activeTargetUid == uid) return
        activeTargetUid = uid
        fetchData()
    }

    private val _dataState = MutableStateFlow(
        contextRepo.selectedContext.value.let { context ->
            AnalysisDataUiState(
                selectedStation = context.station,
                startDate = DateUtils.daysAgo(clock, DateRangePreset.DAYS_30.days - 1),
                endDate = DateUtils.today(clock),
            ).let { state ->
                val range = context.dateRange
                if (range.isComplete) state.copy(startDate = range.startIso.orEmpty(), endDate = range.endIso.orEmpty()) else state
            }
        }
    )
    val dataState: StateFlow<AnalysisDataUiState> = _dataState.asStateFlow()

    private val _csvExportEvent = Channel<Pair<Long, CsvExportEvent>>(Channel.CONFLATED)
    val csvExportEvent: Flow<CsvExportEvent> = _csvExportEvent.receiveAsFlow()
        .filter { (createdAt, event) ->
            val fresh = clock.nowInstant().toEpochMilliseconds() - createdAt <= EXPORT_EVENT_TTL_MS
            if (!fresh && event is CsvExportEvent.Save) discardPendingSave()
            fresh
        }
        .map { (_, event) -> event }

    private var pendingSaveFileName: String?
        get() = savedState[KEY_PENDING_SAVE]
        set(value) {
            if (value == null) savedState.remove<String>(KEY_PENDING_SAVE) else savedState[KEY_PENDING_SAVE] = value
        }

    @OptIn(DelicateCoroutinesApi::class)
    fun savePendingTo(documentUri: String, onDone: (saved: Boolean) -> Unit) {
        viewModelScope.launch(start = CoroutineStart.ATOMIC) {
            withContext(NonCancellable) {
                val csv = takePendingSaveCsv()
                val saved = csv != null && csvFiles.writeDocument(documentUri, csv)
                if (!saved) csvFiles.deleteDocument(documentUri)
                onDone(saved)
            }
        }
    }

    @OptIn(DelicateCoroutinesApi::class)
    internal fun settleSave(documentUri: String, outcome: SaveOutcome) {
        if (outcome == SaveOutcome.SAVED) return
        viewModelScope.launch(start = CoroutineStart.ATOMIC) {
            withContext(NonCancellable) { csvFiles.deleteDocument(documentUri) }
        }
    }

    internal suspend fun takePendingSaveCsv(): String? {
        val fileName = pendingSaveFileName ?: return null
        pendingSaveFileName = null
        return try {
            pendingExports.read(fileName)
        } finally {
            withContext(NonCancellable) { pendingExports.delete(fileName) }
        }
    }

    fun discardPendingSave() {
        val fileName = pendingSaveFileName ?: return
        pendingSaveFileName = null
        viewModelScope.launch { pendingExports.delete(fileName) }
    }

    private val orchestrator = AnalysisOrchestrator(scope = viewModelScope)

    private val loader = AnalysisDataLoader(
        orchestrator,
        _dataState,
        diaryEntries,
        dayMarks,
        medications,
        getMergedPollenData,
        showOwnData = { showOwnData },
        activeTargetUid = { activeTargetUid },
        monitoredSymptomIds = { currentMonitoredSymptomIds },
        today = { DateUtils.today(clock) }
    )

    init {
        viewModelScope.launch {
            profileStore.showSymptomsFlow.collect { enabled ->
                _dataState.update { it.copy(showSymptoms = enabled) }
            }
        }
    }

    fun setStation(station: PollenStation) {
        if (_dataState.getAndUpdate { it.copy(selectedStation = station) }.selectedStation == station) return
        fetchData()
    }

    fun toggleIndicator(id: Int) {
        _dataState.update { state ->
            val ids = state.selectedIndicatorIds
            state.copy(selectedIndicatorIds = if (id in ids) ids - id else ids + id)
        }
        fetchData()
    }

    fun setIndicators(ids: Set<Int>) {
        _dataState.update { it.copy(selectedIndicatorIds = ids) }
        fetchData()
    }

    fun setDateRange(start: String, end: String) {
        val range = DateRange.of(start, end)
        val newStart = range.startIso ?: start
        val newEnd = range.endIso ?: end
        val before = _dataState.getAndUpdate { it.copy(startDate = newStart, endDate = newEnd) }
        if (newStart == before.startDate && newEnd == before.endDate) return
        fetchData()
    }

    fun toggleShowSymptoms() {
        profileStore.setShowSymptoms(!_dataState.value.showSymptoms)
    }

    fun toggleShowMedications() {
        _dataState.update { it.copy(showMedications = !it.showMedications) }
    }

    fun toggleShowSum() {
        _dataState.update { it.copy(showSumSeries = !it.showSumSeries) }
    }

    fun selectAllIndicators() {
        val allIds = PollenIndicator.entries.map { it.id }.toSet()
        _dataState.update { it.copy(selectedIndicatorIds = allIds) }
        fetchData()
    }

    fun deselectAllIndicators() {
        _dataState.update { it.copy(selectedIndicatorIds = emptySet()) }
        fetchData()
    }

    fun zoomIn() {
        _dataState.update { it.copy(zoomLevel = (it.zoomLevel + 0.5f).coerceAtMost(4.0f)) }
    }

    fun zoomOut() {
        _dataState.update { it.copy(zoomLevel = (it.zoomLevel - 0.5f).coerceAtLeast(1.0f)) }
    }

    fun resetZoom() {
        _dataState.update { it.copy(zoomLevel = 1.0f) }
    }

    fun setZoom(zoom: Float) {
        _dataState.update { it.copy(zoomLevel = zoom.coerceIn(1f, 4f)) }
    }

    private var startZoomApplied = false

    fun applyStartZoom(largeWindow: Boolean) {
        if (startZoomApplied || !largeWindow) return
        startZoomApplied = true
        setZoom(startZoom(_dataState.value.zoomLevel, largeWindow))
    }

    fun exportFileName(startDate: String, endDate: String, selectedKeys: Set<String>, lang: AppLanguage): String =
        ExportCsvUseCase.suggestFileName(
            DateRange.of(startDate, endDate),
            buildPersonExportBlock.displayNames(selectedKeys, lang)
        )

    private val exportAllergenKeys = MutableStateFlow<Set<String>>(emptySet())

    suspend fun trackExportAllergens(startDate: String, endDate: String, keys: List<String>) {
        exportAllergenKeys.value = emptySet()
        keysWithAllergens(startDate, endDate, keys).collect { exportAllergenKeys.value = it }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun keysWithAllergens(startDate: String, endDate: String, keys: List<String>): Flow<Set<String>> = combine(
        ownRemoteData.remoteOwnDiaryDetails,
        linkedChildrenData.childrenDiaryDetails,
        dependentsData.dependentDiaryDetails
    ) { _, _, _ -> }.mapLatest {
        try {
            keys.filterTo(LinkedHashSet()) { key ->
                buildPersonExportBlock(key, startDate, endDate, emptySet(), ET).allergensByDate.isNotEmpty()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "export allergens unreadable", e)
            emptySet()
        }
    }

    fun exportCsv(
        action: CsvExportAction,
        lang: AppLanguage = ET,
        selectedKeys: Set<String> = setOf("self")
    ) {
        val state = _dataState.value
        val monitoredSymptomIds = currentMonitoredSymptomIds
        viewModelScope.launch {
            val event = try {
                val input = buildExportInput(state, monitoredSymptomIds, lang, selectedKeys)
                val csv = exportCsvUseCase(input, lang)
                val fileName = exportFileName(state.startDate, state.endDate, selectedKeys, lang)
                val payload = CsvExportPayload(csv = csv, fileName = fileName)
                when (action) {
                    CsvExportAction.SAVE -> if (stagePendingSave(payload)) CsvExportEvent.Save(payload) else CsvExportEvent.Failed
                    CsvExportAction.SHARE -> csvFiles.writeShareFile(payload.fileName, payload.csv)
                        ?.let { CsvExportEvent.Share(payload, it) } ?: CsvExportEvent.ShareFailed
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "csv export failed", e)
                CsvExportEvent.Failed
            }
            _csvExportEvent.send(clock.nowInstant().toEpochMilliseconds() to event)
        }
    }

    private suspend fun stagePendingSave(payload: CsvExportPayload): Boolean {
        val fileName = "pending-${Uuid.random()}.csv"
        if (!pendingExports.write(fileName, payload.csv)) {
            pendingSaveFileName = null
            return false
        }
        pendingSaveFileName = fileName
        return true
    }

    private var currentMonitoredSymptomIds: Set<Long> = profileStore.getMonitoredSymptomIds()

    fun updateMonitoredSymptomIds(ids: Set<Long>) {
        if (currentMonitoredSymptomIds == ids) return
        currentMonitoredSymptomIds = ids
        fetchData()
    }

    fun setSyncedSymptomRecords(records: List<SymptomRecord>): Unit = loader.setSyncedSymptomRecords(records)

    fun setExternalSymptomData(
        marks: List<SymptomMark>,
        entries: List<DiaryEntry>,
        allergensByDate: Map<String, List<AllergenEvent>> = emptyMap(),
        symptomIdsByDate: Map<String, List<Long>> = emptyMap(),
        diarySymptomsByDate: Map<String, List<DiarySymptom>> = emptyMap()
    ): Unit = loader.setExternalSymptomData(marks, entries, allergensByDate, symptomIdsByDate, diarySymptomsByDate)

    fun setExternalMedicationData(entries: List<MedicationEntry>, records: List<MedicationRecord>): Unit =
        loader.setExternalMedicationData(entries, records)

    internal fun setOwnRemoteData(
        marks: List<SymptomMark>,
        medicationEntries: List<MedicationEntry>,
        medicationRecords: List<MedicationRecord>,
        diary: List<PlacedDiaryEntry> = emptyList()
    ): Unit = loader.setOwnRemoteData(marks, medicationEntries, medicationRecords, diary)

    fun clearOwnRemoteData(): Unit = loader.clearOwnRemoteData()

    fun fetchData(): Unit = loader.fetchData()

    private suspend fun buildExportInput(
        state: AnalysisDataUiState,
        monitoredSymptomIds: Set<Long>,
        lang: AppLanguage,
        selectedKeys: Set<String>
    ): ExportInput {
        val names = buildPersonExportBlock.displayNames(selectedKeys, lang)
        val people = selectedKeys.mapIndexed { i, key ->
            buildPersonExportBlock(key, state.startDate, state.endDate, monitoredSymptomIds, lang).copy(displayName = names[i])
        }

        return ExportInput(
            measurements = state.measurements,
            selectedIndicatorIds = state.selectedIndicatorIds,
            dateRange = DateRange.of(state.startDate, state.endDate),
            stationName = state.selectedStation.name(lang),
            people = people,
            defaultPersonName = AppStrings.get("pollen.mine", lang)
        )
    }

    val headerExpanded: StateFlow<Boolean> = savedState.getStateFlow(KEY_ANALYSIS_HEADER, false)

    fun setHeaderExpanded(expanded: Boolean) {
        savedState[KEY_ANALYSIS_HEADER] = expanded
    }

    private val catalog: StateFlow<List<SymptomRecord>> = flow { emitAll(symptomCatalog.getAllSymptoms()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), emptyList())

    private val feed = AnalysisSyncedFeed(contextRepo, ownRemoteData, linkedChildrenData, dependentsData)

    private val readiness = SyncReadinessSource(syncAuth, linkedChildrenData, dependentsData, listenerSettlement)

    private val personCourses: StateFlow<PersonCourses?> = observePersonCourses()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    private val stateSources: List<StateFlow<*>> = listOf(
        _dataState, headerExpanded, contextRepo.selectedContext, profileStore.profileFlow,
        linkedChildrenData.linkedChildren, dependentsData.dependents, catalog, personCourses, exportAllergenKeys
    ) + readiness.sources

    private fun stateNow(): AnalysisScreenState {
        val context = contextRepo.selectedContext.value
        return stateOf(context, medicationChoiceOf(personCourses.value, context))
    }

    private fun stateOf(context: SelectedAppContext, medicationChoice: MedicationChoice) = AnalysisScreenState(
        data = _dataState.value.let { it.copy(medicationPeriods = medicationChoice.shown(it.medicationPeriods)) },
        medicationChoice = medicationChoice,
        headerExpanded = headerExpanded.value,
        selectedContext = context,
        profile = profileStore.profileFlow.value,
        linkedChildren = linkedChildrenData.linkedChildren.value,
        dependents = dependentsData.dependents.value,
        allSymptoms = catalog.value,
        exportReadiness = readiness.now(),
        exportAllergenKeys = exportAllergenKeys.value
    )

    private val _uiState = MutableStateFlow(stateNow())

    val uiState: StateFlow<AnalysisScreenState> = _uiState.asStateFlow()

    fun refreshUiState(): StateFlow<AnalysisScreenState> {
        applyFeed()
        _uiState.value = stateNow()
        return uiState
    }

    private var appliedFeed: Pair<AnalysisSyncedSnapshot, List<SymptomRecord>>? = null

    private fun applyFeed(forceFetch: Boolean = false) {
        val key = feed.snapshot() to catalog.value
        if (key == appliedFeed && !forceFetch) return
        appliedFeed = key
        val (snapshot, localSymptoms) = key
        val context = snapshot.context
        val data = analysisDataFeed(snapshot, localSymptoms)
        loader.batch(forceFetch) {
            setStation(context.station)
            val range = context.dateRange
            if (range.isComplete) setDateRange(range.startIso.orEmpty(), range.endIso.orEmpty())
            setShowOwnData(snapshot.showOwnData)
            setActiveTargetUid(context.activePerson.targetUid())
            refetchOnMeasuredDayChange(context.lastMeasuredDate)
            setSyncedSymptomRecords(data.syncedSymptomRecords)
            setExternalSymptomData(
                data.externalMarks,
                data.externalEntries,
                data.childAllergensByDate,
                data.childSymptomIdsByDate,
                data.childDiarySymptomsByDate
            )
            val own = data.ownRemote
            setOwnRemoteData(own.marks, own.medicationEntries, own.medicationRecords, own.diary)
            setExternalMedicationData(data.externalMedicationEntries, data.externalMedicationRecords)
        }
    }

    init {
        applyFeed(forceFetch = true)
        viewModelScope.launch {
            SharingStarted.WhileSubscribed(5.seconds).command(_uiState.subscriptionCount)
                .distinctUntilChanged()
                .collectLatest { command ->
                    if (command != SharingCommand.START) return@collectLatest
                    combine(stateSources + feed.sources) { }.collect {
                        applyFeed()
                        _uiState.value = stateNow()
                    }
                }
        }
        viewModelScope.launch { pendingExports.deleteAllExcept(pendingSaveFileName) }
        viewModelScope.launch { csvFiles.deleteOldShareFiles() }

        viewModelScope.launch {
            contextRepo.selectedContext.map { it.monitoredSymptomIds }.distinctUntilChanged().collect { updateMonitoredSymptomIds(it) }
        }
    }
}

private const val LARGE_WINDOW_START_ZOOM = 1.5f

internal fun startZoom(zoomLevel: Float, largeWindow: Boolean): Float =
    if (largeWindow) zoomLevel.coerceAtLeast(LARGE_WINDOW_START_ZOOM) else zoomLevel
