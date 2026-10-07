package ee.nano.ui.analysis

import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.util.AppLanguage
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
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.usecase.ExportInput
import ee.nano.domain.usecase.BuildPersonExportBlockUseCase
import ee.nano.domain.enum.AnalysisViewMode
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation

import ee.nano.util.AppLog
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.analysis.AnalysisOrchestrator
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IPendingExportFileStore
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import ee.nano.util.IClock
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private const val TAG = "AnalysisDataViewModel"

internal const val EXPORT_EVENT_TTL_MS = 30_000L

internal const val KEY_PENDING_SAVE = "analysis.pendingSaveFileName"


data class AnalysisDataUiState(
    val isLoading: Boolean = false,
    val loadFailed: Boolean = false,
    val measurements: List<OieMeasurement> = emptyList(),
    val selectedStation: OieStation = OieStation.DEFAULT,
    val selectedIndicatorIds: Set<Int> = OieIndicator.values().map { it.id }.toSet(),
    val startDate: String = DateUtils.daysAgo(29),
    val endDate: String = DateUtils.today(),
    val viewMode: AnalysisViewMode = AnalysisViewMode.GRAPH,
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
    data class Share(override val payload: CsvExportPayload) : Ready

    data object Failed : CsvExportEvent
}

class AnalysisDataViewModel(
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val profileStore: IUserProfileRepository,
    private val clock:        IClock,
    private val getMergedOieData: GetMergedOieDataUseCase,
    private val exportCsvUseCase: ExportCsvUseCase,
    private val buildPersonExportBlock: BuildPersonExportBlockUseCase,
    private val contextRepo: ISelectedContextRepository,
    private val pendingExports: IPendingExportFileStore,
    private val savedState: SavedStateHandle
) : ViewModel() {

    private var lastMeasuredDate: String? = null

    fun setLastMeasuredDate(date: String?) {
        if (lastMeasuredDate == date) return
        lastMeasuredDate = date
        fetchData()
    }

    private var showOwnData: Boolean = true

    fun setShowOwnData(show: Boolean) {
        if (show == showOwnData) return
        showOwnData = show
        fetchData()
    }

    private var activeTargetUid: String? = null

    fun setActiveTargetUid(uid: String?) {
        if (activeTargetUid == uid) return
        activeTargetUid = uid
        fetchData()
    }

    private val _uiState = MutableStateFlow(
        AnalysisDataUiState(
            selectedStation = profileStore.getSelectedStation()
        )
    )
    val uiState: StateFlow<AnalysisDataUiState> = _uiState.asStateFlow()

    private val _csvExportEvent = Channel<Pair<Long, CsvExportEvent>>(Channel.CONFLATED)
    val csvExportEvent: Flow<CsvExportEvent> = _csvExportEvent.receiveAsFlow()
        .filter { (createdAt, event) ->
            val fresh = clock.nowInstant().toEpochMilli() - createdAt <= EXPORT_EVENT_TTL_MS
            if (!fresh && event is CsvExportEvent.Save) discardPendingSave()
            fresh
        }
        .map { (_, event) -> event }

    private var pendingSaveFileName: String?
        get() = savedState[KEY_PENDING_SAVE]
        set(value) {
            if (value == null) savedState.remove<String>(KEY_PENDING_SAVE) else savedState[KEY_PENDING_SAVE] = value
        }

    fun savePendingTo(writeCsv: suspend (String) -> Boolean, onDone: suspend (saved: Boolean) -> Unit) {
        viewModelScope.launch {
            val csv = takePendingSaveCsv()
            onDone(csv != null && writeCsv(csv))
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
        orchestrator, _uiState, diaryEntries, dayMarks, medications, getMergedOieData,
        showOwnData = { showOwnData },
        activeTargetUid = { activeTargetUid },
        monitoredSymptomIds = { currentMonitoredSymptomIds }
    )

    init {
        fetchData()
        loadAllSymptoms()

        viewModelScope.launch {
            profileStore.showSymptomsFlow.collect { enabled ->
                if (_uiState.value.showSymptoms != enabled) {
                    _uiState.value = _uiState.value.copy(showSymptoms = enabled)
                }
            }
        }
    }

    fun setStation(station: OieStation) {
        if (_uiState.value.selectedStation == station) return
        _uiState.value = _uiState.value.copy(selectedStation = station)
        fetchData()
    }

    fun toggleIndicator(id: Int) {
        val current = _uiState.value.selectedIndicatorIds.toMutableSet()
        if (id in current) current.remove(id) else current.add(id)
        _uiState.value = _uiState.value.copy(selectedIndicatorIds = current)
        fetchData()
    }

    fun setIndicators(ids: Set<Int>) {
        _uiState.value = _uiState.value.copy(selectedIndicatorIds = ids)
        fetchData()
    }

    fun setDateRange(start: String, end: String) {
        val range = DateRange.of(start, end)
        val newStart = range.startIso ?: start
        val newEnd = range.endIso ?: end
        if (newStart == _uiState.value.startDate && newEnd == _uiState.value.endDate) return

        _uiState.value = _uiState.value.copy(
            startDate = newStart,
            endDate = newEnd
        )
        fetchData()
    }

    fun setViewMode(mode: AnalysisViewMode) {
        _uiState.value = _uiState.value.copy(viewMode = mode)
    }

    fun toggleShowSymptoms() {
        profileStore.setShowSymptoms(!_uiState.value.showSymptoms)
    }

    fun toggleShowMedications() {
        _uiState.value = _uiState.value.copy(showMedications = !_uiState.value.showMedications)
    }

    fun toggleShowSum() {
        _uiState.value = _uiState.value.copy(showSumSeries = !_uiState.value.showSumSeries)
    }

    fun selectAllIndicators() {
        val allIds = OieIndicator.values().map { it.id }.toSet()
        _uiState.value = _uiState.value.copy(selectedIndicatorIds = allIds)
        fetchData()
    }

    fun deselectAllIndicators() {
        _uiState.value = _uiState.value.copy(selectedIndicatorIds = emptySet())
        fetchData()
    }

    fun zoomIn() {
        _uiState.value = _uiState.value.copy(zoomLevel = (_uiState.value.zoomLevel + 0.5f).coerceAtMost(4.0f))
    }

    fun zoomOut() {
        _uiState.value = _uiState.value.copy(zoomLevel = (_uiState.value.zoomLevel - 0.5f).coerceAtLeast(1.0f))
    }

    fun resetZoom() {
        _uiState.value = _uiState.value.copy(zoomLevel = 1.0f)
    }

    fun setZoom(zoom: Float) {
        _uiState.value = _uiState.value.copy(zoomLevel = zoom.coerceIn(1f, 4f))
    }

    private var startZoomApplied = false

    fun applyStartZoom(isTablet: Boolean) {
        if (startZoomApplied) return
        startZoomApplied = true
        setZoom(startZoom(_uiState.value.zoomLevel, isTablet))
    }

    fun exportCsv(
        action: CsvExportAction,
        lang: AppLanguage = AppLanguage.ET,
        selectedKeys: Set<String> = setOf("self")
    ) {
        val state = _uiState.value
        val monitoredSymptomIds = currentMonitoredSymptomIds
        viewModelScope.launch {
            val event = try {
                val input = buildExportInput(state, monitoredSymptomIds, lang, selectedKeys)
                val csv = exportCsvUseCase(input, lang)
                val fileName = ExportCsvUseCase.suggestFileName(input.dateRange, input.people.map { it.displayName })
                val payload = CsvExportPayload(csv = csv, fileName = fileName)
                when (action) {
                    CsvExportAction.SAVE -> if (stagePendingSave(payload)) CsvExportEvent.Save(payload) else CsvExportEvent.Failed
                    CsvExportAction.SHARE -> CsvExportEvent.Share(payload)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "csv export failed", e)
                CsvExportEvent.Failed
            }
            _csvExportEvent.send(clock.nowInstant().toEpochMilli() to event)
        }
    }

    private suspend fun stagePendingSave(payload: CsvExportPayload): Boolean {
        val fileName = "pending-${UUID.randomUUID()}.csv"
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

    private val _allSymptoms = MutableStateFlow<List<SymptomRecord>>(emptyList())
    val allSymptoms: StateFlow<List<SymptomRecord>> = _allSymptoms.asStateFlow()

    private fun loadAllSymptoms() {
        viewModelScope.launch {
            try { _allSymptoms.value = symptomCatalog.getAllSymptomsOnce() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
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

    fun setOwnRemoteData(
        marks:            List<SymptomMark>,
        medicationEntries: List<MedicationEntry>,
        medicationRecords: List<MedicationRecord>,
        allergensByDate: Map<String, List<AllergenEvent>> = emptyMap(),
        symptomIdsByDate: Map<String, List<Long>> = emptyMap(),
        diarySymptomsByDate: Map<String, List<DiarySymptom>> = emptyMap()
    ): Unit = loader.setOwnRemoteData(marks, medicationEntries, medicationRecords, allergensByDate, symptomIdsByDate, diarySymptomsByDate)

    fun clearOwnRemoteData(): Unit = loader.clearOwnRemoteData()

    fun fetchData(): Unit = loader.fetchData()

    private suspend fun buildExportInput(
        state: AnalysisDataUiState,
        monitoredSymptomIds: Set<Long>,
        lang: AppLanguage,
        selectedKeys: Set<String>
    ): ExportInput {
        val people = selectedKeys.map { key ->
            buildPersonExportBlock(key, state.startDate, state.endDate, monitoredSymptomIds, lang)
        }

        return ExportInput(
            measurements = state.measurements,
            selectedIndicatorIds = state.selectedIndicatorIds,
            dateRange = DateRange.of(state.startDate, state.endDate),
            stationName = state.selectedStation.name(lang),
            people = people,
            defaultPersonName = AppStrings.get("oie.mine", lang)
        )
    }

    init {
        viewModelScope.launch { pendingExports.deleteAllExcept(pendingSaveFileName) }

        viewModelScope.launch {
            contextRepo.selectedContext.map { it.monitoredSymptomIds }.distinctUntilChanged().collect { updateMonitoredSymptomIds(it) }
        }
    }
}

private const val TABLET_START_ZOOM = 1.5f

internal fun startZoom(zoomLevel: Float, isTablet: Boolean): Float =
    if (isTablet) zoomLevel.coerceAtLeast(TABLET_START_ZOOM) else zoomLevel
