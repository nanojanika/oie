package ee.nano.ui.analysis

import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.OieRepository
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.HealthEvent
import ee.nano.domain.model.HealthEventAggregator
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationTakenFact
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.QuickMark
import ee.nano.domain.enum.TimeSlot
import java.util.Locale
import ee.nano.data.remote.DiaryEntryWithDetails
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.usecase.ExportInput
import ee.nano.domain.enum.AnalysisViewMode
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation
import ee.nano.sync.SyncViewModel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.analysis.AnalysisOrchestrator
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import ee.nano.util.IClock
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val TAG = "AnalysisDataViewModel"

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
    val symptomIdsByDate: Map<String, List<Long>> = emptyMap()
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
    val payload: CsvExportPayload

    data class Save(override val payload: CsvExportPayload) : CsvExportEvent
    data class Share(override val payload: CsvExportPayload) : CsvExportEvent
}

class AnalysisDataViewModel(
    private val dao:          DiaryDao,
    private val repo:         OieRepository,
    private val profileStore: UserProfileStore,
    private val clock:        IClock,
    private val getMergedOieData: GetMergedOieDataUseCase
) : ViewModel() {

    private var lastMeasuredDate: String? = null

    fun setLastMeasuredDate(date: String?) {
        if (lastMeasuredDate == date) return
        lastMeasuredDate = date
        fetchData()
    }

    private var externalSymptomMarks: List<SymptomMark> = emptyList()
    private var externalDiaryEntries: List<DiaryEntry>  = emptyList()
    private var externalAllergensByDate: Map<String, List<AllergenEvent>> = emptyMap()
    private var externalSymptomIdsByDate: Map<String, List<Long>> = emptyMap()
    private var externalDiarySymptomsByDate: Map<String, List<DiarySymptom>> = emptyMap()

    private var ownRemoteSymptomMarks:      List<SymptomMark>      = emptyList()
    private var ownRemoteMedicationEntries: List<MedicationEntry>  = emptyList()
    private var ownRemoteMedicationRecords: List<MedicationRecord> = emptyList()
    private var ownRemoteAllergensByDate: Map<String, List<AllergenEvent>> = emptyMap()
    private var ownRemoteSymptomIdsByDate: Map<String, List<Long>> = emptyMap()
    private var ownRemoteDiarySymptomsByDate: Map<String, List<DiarySymptom>> = emptyMap()

    private var externalMedicationEntries: List<MedicationEntry>  = emptyList()
    private var externalMedicationRecords: List<MedicationRecord> = emptyList()
    private val exportCsvUseCase = ExportCsvUseCase()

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

    private var isGuestMode: Boolean = false

    fun setGuestMode(enabled: Boolean) {
        if (enabled == isGuestMode) return
        isGuestMode = enabled
        fetchData()
    }

    private val _uiState = MutableStateFlow(
        AnalysisDataUiState(
            selectedStation = profileStore.getSelectedStation()
        )
    )
    val uiState: StateFlow<AnalysisDataUiState> = _uiState.asStateFlow()

    private val _csvExportEvent = MutableSharedFlow<CsvExportEvent>(replay = 0)
    val csvExportEvent: SharedFlow<CsvExportEvent> = _csvExportEvent.asSharedFlow()

    private val orchestrator = AnalysisOrchestrator(scope = viewModelScope)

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

    fun exportCsv(
        action: CsvExportAction,
        lang: AppLanguage = AppLanguage.ET,
        selectedKeys: Set<String> = setOf("self"),
        syncViewModel: SyncViewModel? = null
    ) {
        val state = _uiState.value
        viewModelScope.launch {
            val input = buildExportInput(state, currentMonitoredSymptomIds, lang, selectedKeys, syncViewModel)
            val csv = exportCsvUseCase(input, lang)
            val fileName = ExportCsvUseCase.suggestFileName(input.dateRange, input.people.map { it.displayName })
            val payload = CsvExportPayload(csv = csv, fileName = fileName)
            _csvExportEvent.emit(
                when (action) {
                    CsvExportAction.SAVE -> CsvExportEvent.Save(payload)
                    CsvExportAction.SHARE -> CsvExportEvent.Share(payload)
                }
            )
        }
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
            try { _allSymptoms.value = dao.getAllSymptomsOnce() } catch (_: Exception) {}
        }
    }

    fun setExternalSymptomData(
        marks: List<SymptomMark>,
        diaryEntries: List<DiaryEntry>,
        allergensByDate: Map<String, List<AllergenEvent>> = emptyMap(),
        symptomIdsByDate: Map<String, List<Long>> = emptyMap(),
        diarySymptomsByDate: Map<String, List<DiarySymptom>> = emptyMap()
    ) {
        if (marks == externalSymptomMarks &&
            diaryEntries == externalDiaryEntries &&
            allergensByDate == externalAllergensByDate &&
            symptomIdsByDate == externalSymptomIdsByDate &&
            diarySymptomsByDate == externalDiarySymptomsByDate) return
        externalSymptomMarks = marks
        externalDiaryEntries = diaryEntries
        externalAllergensByDate = allergensByDate
        externalSymptomIdsByDate = symptomIdsByDate
        externalDiarySymptomsByDate = diarySymptomsByDate
        fetchData()
    }

    fun setExternalMedicationData(
        entries: List<MedicationEntry>,
        records: List<MedicationRecord>
    ) {
        if (entries == externalMedicationEntries && records == externalMedicationRecords) return
        externalMedicationEntries = entries
        externalMedicationRecords = records
        fetchData()
    }

    fun setOwnRemoteData(
        marks:            List<SymptomMark>,
        medicationEntries: List<MedicationEntry>,
        medicationRecords: List<MedicationRecord>,
        allergensByDate: Map<String, List<AllergenEvent>> = emptyMap(),
        symptomIdsByDate: Map<String, List<Long>> = emptyMap(),
        diarySymptomsByDate: Map<String, List<DiarySymptom>> = emptyMap()
    ) {
        if (marks == ownRemoteSymptomMarks &&
            medicationEntries == ownRemoteMedicationEntries &&
            medicationRecords == ownRemoteMedicationRecords &&
            allergensByDate == ownRemoteAllergensByDate &&
            symptomIdsByDate == ownRemoteSymptomIdsByDate &&
            diarySymptomsByDate == ownRemoteDiarySymptomsByDate) return
        ownRemoteSymptomMarks      = marks
        ownRemoteMedicationEntries = medicationEntries
        ownRemoteMedicationRecords = medicationRecords
        ownRemoteAllergensByDate = allergensByDate
        ownRemoteSymptomIdsByDate = symptomIdsByDate
        ownRemoteDiarySymptomsByDate = diarySymptomsByDate
        fetchData()
    }

    fun fetchData() {
        orchestrator.loadAnalysis {
            val state = _uiState.value
            _uiState.value = state.copy(isLoading = true, loadFailed = false)
            try {
                val measurements = if (state.selectedIndicatorIds.isEmpty()) {
                    emptyList()
                } else {
                    getMergedOieData(
                        indicatorIds = state.selectedIndicatorIds,
                        startIso     = state.startDate,
                        endIso       = state.endDate,
                        station      = state.selectedStation
                    )
                }

                val shouldLoadLocalData = !isGuestMode && (showOwnData || activeTargetUid != null)
                val symptomIds = currentMonitoredSymptomIds
                
                val showQuickMarks = symptomIds.isEmpty() || -1L in symptomIds
                val ownMarkedDates: Set<String> = if (shouldLoadLocalData && showQuickMarks) try {
                    dao.getMarkedDatesInRange(state.startDate, state.endDate, activeTargetUid).toSet()
                } catch (_: Exception) {
                    emptySet()
                } else emptySet()
                
                val childMarkDates = if (showQuickMarks) {
                    externalSymptomMarks
                        .filter { it.date in state.startDate..state.endDate }
                        .map    { it.date }
                        .toSet()
                } else emptySet()
                
                val ownRemoteMarkDates = if (showQuickMarks) {
                    ownRemoteSymptomMarks
                        .filter { it.date in state.startDate..state.endDate }
                        .map    { it.date }
                        .toSet()
                } else emptySet()
                val markedDates = ownMarkedDates + childMarkDates + ownRemoteMarkDates

                val ownDiaryEntries: List<DiaryEntry> = if (shouldLoadLocalData) try {
                    dao.getEntriesInRange(state.startDate, state.endDate, activeTargetUid)
                } catch (_: Exception) {
                    emptyList()
                } else emptyList()

                val localAllergensByDate: Map<String, List<AllergenEvent>> = if (shouldLoadLocalData && (symptomIds.isEmpty() || -1L in symptomIds)) try {
                    val entryIdToDate = ownDiaryEntries.associate { it.id to it.date }
                    dao.getAllergensInRange(state.startDate, state.endDate, activeTargetUid)
                        .mapNotNull { allergen ->
                            entryIdToDate[allergen.diaryEntryId]?.let { date ->
                                date to AllergenEvent(allergen.name, allergen.severity)
                            }
                        }
                        .groupBy({ it.first }, { it.second })
                } catch (_: Exception) {
                    emptyMap()
                } else emptyMap()

                val localDiarySymptomsByDate: Map<String, List<DiarySymptom>> = if (shouldLoadLocalData) try {
                    val entryIdToDate = ownDiaryEntries.associate { it.id to it.date }
                    dao.getDiarySymptomsInRange(state.startDate, state.endDate, activeTargetUid)
                        .mapNotNull { ds -> entryIdToDate[ds.diaryEntryId]?.let { date -> date to ds } }
                        .groupBy({ it.first }, { it.second })
                } catch (_: Exception) {
                    emptyMap()
                } else emptyMap()

                val localSymptomIdsByDate: Map<String, List<Long>> = localDiarySymptomsByDate
                    .mapValues { (_, ds) -> ds.filter { symptomIds.isEmpty() || it.symptomId in symptomIds }.map { it.symptomId } }
                    .filterValues { it.isNotEmpty() }

                val severityByDate: Map<String, Int> = symptomFeelingByDate(
                    listOf(
                        localDiarySymptomsByDate,
                        externalDiarySymptomsByDate.filterKeys { it in state.startDate..state.endDate },
                        ownRemoteDiarySymptomsByDate.filterKeys { it in state.startDate..state.endDate }
                    ),
                    symptomIds
                )

                val allergensByDate = mergeAllergensByDate(
                    localAllergensByDate,
                    externalAllergensByDate.filterKeys { it in state.startDate..state.endDate },
                    ownRemoteAllergensByDate.filterKeys { it in state.startDate..state.endDate }
                )
                
                val combinedSymptomIdsByDate = mergeSymptomIdsByDate(
                    localSymptomIdsByDate,
                    externalSymptomIdsByDate.filterKeys { it in state.startDate..state.endDate },
                    ownRemoteSymptomIdsByDate.filterKeys { it in state.startDate..state.endDate }
                )

                val healthEventsByDate = HealthEventAggregator.build(
                    quickMarkDates = markedDates,
                    symptomSeverityByDate = severityByDate,
                    allergensByDate = allergensByDate,
                    symptomIdsByDate = combinedSymptomIdsByDate
                )

                val localMedicationEntries = if (shouldLoadLocalData) {
                    try {
                        dao.getMedicationEntriesInRange(state.startDate, state.endDate, activeTargetUid)
                    } catch (_: Exception) { emptyList() }
                } else emptyList()
                val localMedicationRecords = if (shouldLoadLocalData) {
                    try {
                        dao.getAllMedicationsOnce(activeTargetUid).associateBy { it.id }
                    } catch (_: Exception) { emptyMap() }
                } else emptyMap()
                val localEntryIds    = localMedicationEntries.map { it.id }.toSet()
                val localRecordIds   = localMedicationRecords.keys
                val localRecordNames = localMedicationRecords.values.map { it.name }.toSet()
                val extraRemoteEntries = ownRemoteMedicationEntries
                    .filter { it.id !in localEntryIds &&
                        it.startDate <= state.endDate &&
                        (it.endDate == null || it.endDate >= state.startDate) }
                val extraRemoteRecords = ownRemoteMedicationRecords
                    .filter { it.id !in localRecordIds && it.name !in localRecordNames }
                    .associateBy { it.id }
                val allKnownEntryIds    = localEntryIds + extraRemoteEntries.map { it.id }
                val allKnownRecordIds   = localRecordIds + extraRemoteRecords.keys
                val allKnownRecordNames = localRecordNames + extraRemoteRecords.values.map { it.name }
                val extraExternalEntries = externalMedicationEntries
                    .filter { it.id !in allKnownEntryIds &&
                        it.startDate <= state.endDate &&
                        (it.endDate == null || it.endDate >= state.startDate) }
                val extraExternalRecords = externalMedicationRecords
                    .filter { it.id !in allKnownRecordIds }
                    .associateBy { it.id }
                val medicationEntries = localMedicationEntries + extraRemoteEntries + extraExternalEntries
                val medicationRecords  = localMedicationRecords + extraRemoteRecords + extraExternalRecords
                val medicationPeriods = medicationEntries.mapNotNull { entry ->
                    val record = medicationRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationPeriodDisplay(
                        medicationName       = record.name,
                        category             = record.category,
                        startDate            = entry.startDate,
                        endDate              = entry.endDate,
                        status               = entry.status,
                        reminderType         = entry.reminderType,
                        reminderIntervalDays = entry.reminderIntervalDays,
                        reminderWeekdays     = entry.reminderWeekdays
                    )
                }.sortedByDescending { it.startDate }

                _uiState.value = _uiState.value.copy(
                    isLoading             = false,
                    measurements          = measurements,
                    symptomMarkedDates    = markedDates,
                    symptomSeverityByDate = severityByDate,
                    healthEventsByDate    = healthEventsByDate,
                    medicationPeriods     = medicationPeriods,
                    symptomIdsByDate      = combinedSymptomIdsByDate
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "analysis data load failed", e)
                _uiState.value = _uiState.value.copy(
                    isLoading  = false,
                    loadFailed = true
                )
            }
        }
    }

    private suspend fun buildExportInput(
        state: AnalysisDataUiState,
        monitoredSymptomIds: Set<Long>,
        lang: AppLanguage,
        selectedKeys: Set<String>,
        syncViewModel: SyncViewModel?
    ): ExportInput {
        val people = selectedKeys.map { key ->
            buildPersonExportBlock(key, state, monitoredSymptomIds, lang, syncViewModel)
        }

        return ExportInput(
            measurements = state.measurements,
            selectedIndicatorIds = state.selectedIndicatorIds,
            symptomMarkedDates = state.symptomMarkedDates,
            symptomSeverityByDate = emptyMap(),
            medicationPeriods = state.medicationPeriods,
            enesetunneMarkedDates = state.symptomMarkedDates,
            symptomsByDate = emptyMap(),
            enesetunneHeaderOverride = null,
            dateRange = DateRange.of(state.startDate, state.endDate),
            stationName = state.selectedStation.name(lang),
            people = people,
            defaultPersonName = AppStrings.get("oie.mine", lang)
        )
    }

    private suspend fun buildPersonExportBlock(
        key: String,
        state: AnalysisDataUiState,
        monitoredSymptomIds: Set<Long>,
        lang: AppLanguage,
        syncViewModel: SyncViewModel?
    ): PersonExportBlock {
        val activeSymptomIds = monitoredSymptomIds
        return when {
            key == "self" -> {
                val symptomRecords = dao.getAllSymptomsOnce().associateBy { it.id }
                val shouldLoadLocal = !isGuestMode
                val localMarks = if (shouldLoadLocal) {
                    dao.getMarkedDatesInRange(state.startDate, state.endDate, null).toSet()
                } else emptySet()
                val remoteOwnMarks = syncViewModel?.remoteOwnSymptomMarks?.value
                    ?.filter { it.date in state.startDate..state.endDate }?.map { it.date }?.toSet() ?: emptySet()
                val combinedMarks = localMarks + remoteOwnMarks

                val localDiaryEntries = if (shouldLoadLocal) {
                    dao.getEntriesInRange(state.startDate, state.endDate, null)
                } else emptyList()
                val remoteOwnDiaryEntries = syncViewModel?.remoteOwnDiaryEntries?.value
                    ?.filter { it.date in state.startDate..state.endDate } ?: emptyList()
                val diaryEntries = localDiaryEntries + remoteOwnDiaryEntries
                
                val severityByDate = if (activeSymptomIds.isEmpty()) {
                    diaryEntries.groupBy { it.date }.mapValues { (_, es) -> es.maxOf { it.overallSeverity } }
                } else {
                    val specificIds = activeSymptomIds.filter { it > 0 }
                    val localEntriesWithSymptoms = if (shouldLoadLocal && specificIds.isNotEmpty()) {
                        dao.getEntriesWithSymptomsInRange(specificIds, state.startDate, state.endDate, null)
                    } else emptyList()
                    val remoteEntriesWithSymptoms = syncViewModel?.remoteOwnDiaryDetails?.value
                        ?.filter { d -> d.entry.date in state.startDate..state.endDate && d.symptoms.any { it.symptomId in specificIds } }
                        ?.map { it.entry } ?: emptyList()
                    (localEntriesWithSymptoms + remoteEntriesWithSymptoms).groupBy { it.date }.mapValues { (_, es) -> es.maxOf { it.overallSeverity } }
                }

                val localDiarySymptoms = if (shouldLoadLocal) {
                    dao.getDiarySymptomsInRange(state.startDate, state.endDate, null)
                } else emptyList()
                val entryIdToDate = localDiaryEntries.associate { it.id to it.date }
                val localSymptomIdsByDate = localDiarySymptoms
                    .mapNotNull { ds -> entryIdToDate[ds.diaryEntryId]?.let { it to ds.symptomId } }
                    .filter { activeSymptomIds.isEmpty() || it.second in activeSymptomIds }
                    .groupBy({ it.first }, { it.second })
                
                val remoteOwnSymptomIdsByDate = syncViewModel?.remoteOwnDiaryDetails?.value
                    ?.filter { it.entry.date in state.startDate..state.endDate }
                    ?.associate { d -> d.entry.date to d.symptoms.map { it.symptomId }.filter { activeSymptomIds.isEmpty() || it in activeSymptomIds } }
                    ?: emptyMap()
                
                val combinedSymptomIdsByDate = (localSymptomIdsByDate.keys + remoteOwnSymptomIdsByDate.keys).associateWith { date ->
                    (localSymptomIdsByDate[date].orEmpty() + remoteOwnSymptomIdsByDate[date].orEmpty()).distinct()
                }

                val symptomsByDateLabel = combinedSymptomIdsByDate.mapValues { (_, ids) ->
                    ids.mapNotNull { id -> 
                        symptomRecords[id]?.let { "${it.icon} ${AppStrings.translateSymptomName(it.nameEt, lang)}" }
                    }.distinct()
                }

                val localAllergens = if (shouldLoadLocal) {
                    dao.getAllergensInRange(state.startDate, state.endDate, null)
                        .mapNotNull { a -> entryIdToDate[a.diaryEntryId]?.let { it to AllergenEvent(a.name, a.severity) } }
                        .groupBy({ it.first }, { it.second })
                } else emptyMap()
                val remoteAllergens = syncViewModel?.remoteOwnDiaryDetails?.value
                    ?.filter { it.entry.date in state.startDate..state.endDate }
                    ?.associate { d -> d.entry.date to d.allergens.map { AllergenEvent(it.name, it.severity) } }
                    ?: emptyMap()
                val combinedAllergens = (localAllergens.keys + remoteAllergens.keys).associateWith { date ->
                    (localAllergens[date].orEmpty() + remoteAllergens[date].orEmpty())
                }

                val localMedEntries = if (shouldLoadLocal) {
                    dao.getMedicationEntriesInRange(state.startDate, state.endDate, null)
                } else emptyList()
                val localMedRecords = if (shouldLoadLocal) {
                    dao.getAllMedicationsOnce(null).associateBy { it.id }
                } else emptyMap()
                val remoteMedEntries = syncViewModel?.remoteOwnMedicationEntries?.value
                    ?.filter { it.startDate <= state.endDate && (it.endDate == null || it.endDate >= state.startDate) } ?: emptyList()
                val remoteMedRecords = syncViewModel?.remoteOwnMedicationRecords?.value?.associateBy { it.id } ?: emptyMap()
                
                val allMedEntries = localMedEntries + remoteMedEntries
                val allMedRecords = localMedRecords + remoteMedRecords
                val medPeriods = allMedEntries.mapNotNull { entry ->
                    val record = allMedRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationPeriodDisplay(
                        medicationName = record.name,
                        category = record.category,
                        startDate = entry.startDate,
                        endDate = entry.endDate,
                        status = entry.status,
                        reminderType = entry.reminderType,
                        reminderIntervalDays = entry.reminderIntervalDays,
                        reminderWeekdays = entry.reminderWeekdays
                    )
                }

                val medTaken = loadMedicationTakenFacts(state.startDate, state.endDate, null)
                val remoteMedTaken = syncViewModel?.remoteOwnMedicationTakenLogs?.value
                    ?.filter { it.date in state.startDate..state.endDate }
                    ?.mapNotNull { log ->
                        val entry = allMedEntries.find { it.id == log.medicationEntryId } ?: return@mapNotNull null
                        val record = allMedRecords[entry.medicationId] ?: return@mapNotNull null
                        MedicationTakenFact(date = log.date, medicationName = record.name, takenByUid = log.takenByUid)
                    } ?: emptyList()

                val quickMarks = ((if (shouldLoadLocal) {
                    dao.getQuickMarksInRange(state.startDate, state.endDate, null)
                } else emptyList()) + syncViewModel?.remoteOwnQuickMarks?.value
                    ?.filter { it.date in state.startDate..state.endDate }.orEmpty())
                    .distinctBy { it.id }

                val localSymptomMarkRecords = if (shouldLoadLocal) {
                    dao.getSymptomMarksInRange(state.startDate, state.endDate, null)
                } else emptyList()
                val remoteOwnSymptomMarkRecords = syncViewModel?.remoteOwnSymptomMarks?.value
                    ?.filter { it.date in state.startDate..state.endDate } ?: emptyList()
                val stationIds = groupStationIdsByDate(
                    diaryEntries.map { it.date to it.stationId } +
                        (localSymptomMarkRecords + remoteOwnSymptomMarkRecords).map { it.date to it.stationId } +
                        quickMarks.map { it.date to it.stationId }
                )

                PersonExportBlock(
                    displayName = syncViewModel?.activeProfile?.value
                        ?.let { "${it.avatar} ${it.nickname.ifBlank { AppStrings.get("oie.mine", lang) }}" }
                        ?: AppStrings.get("oie.mine", lang),
                    symptomMarkedDates = combinedMarks,
                    symptomSeverityByDate = severityByDate,
                    enesetunneMarkedDates = combinedMarks,
                    symptomsByDate = symptomsByDateLabel,
                    allergensByDate = combinedAllergens,
                    quickMarksByDate = quickMarkLabelsByDate(quickMarks, lang),
                    medicationPeriods = medPeriods,
                    medicationTakenLogs = medTaken + remoteMedTaken,
                    stationIdsByDate = stationIds
                )
            }
            key.startsWith("child:") -> {
                val uid = key.removePrefix("child:")
                val records = dao.getAllSymptomsOnce().associateBy { it.id }
                val markRecords = syncViewModel?.childrenSymptomMarks?.value?.get(uid)
                    ?.filter { it.date in state.startDate..state.endDate } ?: emptyList()
                val marks = markRecords.map { it.date }.toSet()
                
                val details = syncViewModel?.childrenDiaryDetails?.value?.get(uid)
                    ?.filter { it.entry.date in state.startDate..state.endDate } ?: emptyList()
                
                val severity = details.associate { it.entry.date to it.entry.overallSeverity }
                
                val symptomsByDate = details.associate { detail ->
                    detail.entry.date to detail.symptoms
                        .filter { activeSymptomIds.isEmpty() || it.symptomId in activeSymptomIds }
                        .mapNotNull { s -> 
                            records[s.symptomId]?.let { "${it.icon} ${AppStrings.translateSymptomName(it.nameEt, lang)}" }
                        }.distinct()
                }

                val allergens = details.associate { detail ->
                    detail.entry.date to detail.allergens.map { AllergenEvent(it.name, it.severity) }
                }

                val medEntries = syncViewModel?.childrenMedicationEntries?.value?.get(uid)
                    ?.filter { it.startDate <= state.endDate && (it.endDate == null || it.endDate >= state.startDate) } ?: emptyList()
                val medRecords = syncViewModel?.childrenMedicationRecords?.value?.get(uid)?.associateBy { it.id } ?: emptyMap()
                val medPeriods = medEntries.mapNotNull { entry ->
                    val record = medRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationPeriodDisplay(
                        medicationName = record.name,
                        category = record.category,
                        startDate = entry.startDate,
                        endDate = entry.endDate,
                        status = entry.status,
                        reminderType = entry.reminderType,
                        reminderIntervalDays = entry.reminderIntervalDays,
                        reminderWeekdays = entry.reminderWeekdays
                    )
                }

                val takenLogs = syncViewModel?.childrenMedicationTakenLogs?.value?.get(uid)
                    ?.filter { it.date in state.startDate..state.endDate } ?: emptyList()
                val medTaken = takenLogs.mapNotNull { log ->
                    val entry = medEntries.find { it.id == log.medicationEntryId } ?: return@mapNotNull null
                    val record = medRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationTakenFact(date = log.date, medicationName = record.name, takenByUid = log.takenByUid)
                }

                val quickMarks = syncViewModel?.childrenQuickMarks?.value?.get(uid)
                    ?.filter { it.date in state.startDate..state.endDate } ?: emptyList()

                PersonExportBlock(
                    displayName = syncViewModel?.getPersonName(uid)?.takeIf { it.isNotBlank() } ?: uid,
                    symptomMarkedDates = marks,
                    symptomSeverityByDate = severity,
                    enesetunneMarkedDates = marks,
                    symptomsByDate = symptomsByDate,
                    allergensByDate = allergens,
                    quickMarksByDate = quickMarkLabelsByDate(quickMarks, lang),
                    medicationPeriods = medPeriods,
                    medicationTakenLogs = medTaken,
                    stationIdsByDate = groupStationIdsByDate(
                        details.map { it.entry.date to it.entry.stationId } +
                            markRecords.map { it.date to it.stationId } +
                            quickMarks.map { it.date to it.stationId }
                    )
                )
            }
            key.startsWith("dependent:") -> {
                val id = key.removePrefix("dependent:")
                val loadLocal = !isGuestMode
                val markRecords = ((if (loadLocal) dao.getSymptomMarksInRange(state.startDate, state.endDate, id) else emptyList()) +
                    syncViewModel?.dependentSymptomMarks?.value?.get(id)
                        ?.filter { it.date in state.startDate..state.endDate }.orEmpty())
                    .distinctBy { it.id }
                val marks = markRecords.map { it.date }.toSet()

                val localEntries = if (loadLocal) dao.getEntriesInRange(state.startDate, state.endDate, id) else emptyList()
                val localSymptoms = if (loadLocal) {
                    dao.getDiarySymptomsInRange(state.startDate, state.endDate, id).groupBy { it.diaryEntryId }
                } else emptyMap()
                val localAllergens = if (loadLocal) {
                    dao.getAllergensInRange(state.startDate, state.endDate, id).groupBy { it.diaryEntryId }
                } else emptyMap()
                val details = (localEntries.map { entry ->
                    DiaryEntryWithDetails(entry, localSymptoms[entry.id].orEmpty(), localAllergens[entry.id].orEmpty())
                } + syncViewModel?.dependentDiaryDetails?.value?.get(id)
                    ?.filter { it.entry.date in state.startDate..state.endDate }.orEmpty())
                    .distinctBy { it.entry.id }
                val symptomRecords = details.flatMap { it.symptomRecords }.associateBy { it.id } +
                    dao.getAllSymptomsOnce().associateBy { it.id }
                val severity = details.groupBy { it.entry.date }
                    .mapValues { (_, ds) -> ds.maxOf { it.entry.overallSeverity } }
                val symptomsByDate = details.groupBy { it.entry.date }.mapValues { (_, ds) ->
                    ds.flatMap { it.symptoms }
                        .filter { activeSymptomIds.isEmpty() || it.symptomId in activeSymptomIds }
                        .mapNotNull { s ->
                            symptomRecords[s.symptomId]?.let { "${it.icon} ${AppStrings.translateSymptomName(it.nameEt, lang)}" }
                        }.distinct()
                }.filterValues { it.isNotEmpty() }
                val allergens = details.groupBy { it.entry.date }.mapValues { (_, ds) ->
                    ds.flatMap { d -> d.allergens.map { AllergenEvent(it.name, it.severity) } }
                }.filterValues { it.isNotEmpty() }
                val quickMarks = ((if (loadLocal) dao.getQuickMarksInRange(state.startDate, state.endDate, id) else emptyList()) +
                    syncViewModel?.dependentQuickMarks?.value?.get(id)
                        ?.filter { it.date in state.startDate..state.endDate }.orEmpty())
                    .distinctBy { it.id }
                
                val medEntries = syncViewModel?.dependentMedicationEntries?.value?.get(id)
                    ?.filter { it.startDate <= state.endDate && (it.endDate == null || it.endDate >= state.startDate) } ?: emptyList()
                val medRecords = syncViewModel?.dependentMedicationRecords?.value?.get(id)?.associateBy { it.id } ?: emptyMap()
                val medPeriods = medEntries.mapNotNull { entry ->
                    val record = medRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationPeriodDisplay(
                        medicationName = record.name,
                        category = record.category,
                        startDate = entry.startDate,
                        endDate = entry.endDate,
                        status = entry.status,
                        reminderType = entry.reminderType,
                        reminderIntervalDays = entry.reminderIntervalDays,
                        reminderWeekdays = entry.reminderWeekdays
                    )
                }

                val takenLogs = syncViewModel?.dependentMedicationTakenLogs?.value?.get(id)
                    ?.filter { it.date in state.startDate..state.endDate } ?: emptyList()
                val medTaken = takenLogs.mapNotNull { log ->
                    val entry = medEntries.find { it.id == log.medicationEntryId } ?: return@mapNotNull null
                    val record = medRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationTakenFact(date = log.date, medicationName = record.name, takenByUid = log.takenByUid)
                }

                PersonExportBlock(
                    displayName = syncViewModel?.getPersonName(id)?.takeIf { it.isNotBlank() } ?: id,
                    symptomMarkedDates = marks,
                    symptomSeverityByDate = severity,
                    enesetunneMarkedDates = marks,
                    symptomsByDate = symptomsByDate,
                    allergensByDate = allergens,
                    quickMarksByDate = quickMarkLabelsByDate(quickMarks, lang),
                    medicationPeriods = medPeriods,
                    medicationTakenLogs = medTaken,
                    stationIdsByDate = groupStationIdsByDate(
                        details.map { it.entry.date to it.entry.stationId } +
                            markRecords.map { it.date to it.stationId } +
                            quickMarks.map { it.date to it.stationId }
                    )
                )
            }
            else -> PersonExportBlock(displayName = key)
        }
    }

    private suspend fun loadMedicationTakenFacts(startDate: String, endDate: String, targetUid: String?): List<MedicationTakenFact> {
        val entries = try {
            dao.getMedicationEntriesInRange(startDate, endDate, targetUid).associateBy { it.id }
        } catch (_: Exception) { emptyMap() }
        val records = try {
            dao.getAllMedicationsOnce(targetUid).associateBy { it.id }
        } catch (_: Exception) { emptyMap() }
        return try {
            dao.getMedicationTakenLogsInRange(startDate, endDate, targetUid).mapNotNull { log ->
                val entry = entries[log.medicationEntryId] ?: return@mapNotNull null
                val record = records[entry.medicationId] ?: return@mapNotNull null
                MedicationTakenFact(
                    date = log.date,
                    medicationName = record.name,
                    takenByUid = log.takenByUid
                )
            }
        } catch (_: Exception) { emptyList() }
    }
}

internal fun quickMarkLabelsByDate(marks: List<QuickMark>, lang: AppLanguage): Map<String, List<String>> =
    marks.groupBy { it.date }.mapValues { (_, day) ->
        day.sortedWith(compareBy<QuickMark>({ it.clockHour() }, { it.timeSlot == TimeSlot.HOURLY }, { it.createdAt }))
            .map { mark ->
                val hour = mark.hour?.takeIf { it in 0..23 }
                val time = if (mark.timeSlot == TimeSlot.HOURLY && hour != null) {
                    String.format(Locale.ROOT, "%02d:00", hour)
                } else mark.timeSlot.label(lang)
                "${mark.icon} $time"
            }
    }

private fun QuickMark.clockHour(): Int = when (timeSlot) {
    TimeSlot.FULL_DAY -> -1
    TimeSlot.MORNING -> 6
    TimeSlot.DAY -> 12
    TimeSlot.EVENING -> 18
    TimeSlot.NIGHT -> 22
    TimeSlot.HOURLY -> hour?.takeIf { it in 0..23 } ?: 24
}

private fun groupStationIdsByDate(pairs: List<Pair<String, Int>>): Map<String, Set<Int>> =
    pairs.groupBy({ it.first }, { it.second }).mapValues { (_, ids) -> ids.toSet() }

private fun mergeAllergensByDate(
    vararg sources: Map<String, List<AllergenEvent>>
): Map<String, List<AllergenEvent>> =
    sources
        .flatMap { it.entries }
        .groupBy({ it.key }, { it.value })
        .mapValues { (_, lists) -> lists.flatten() }

internal fun symptomFeelingByDate(
    sources: List<Map<String, List<DiarySymptom>>>,
    monitoredIds: Set<Long>
): Map<String, Int> =
    sources
        .flatMap { it.entries }
        .flatMap { (date, symptoms) -> symptoms.map { date to it } }
        .filter { (_, s) -> (monitoredIds.isEmpty() || s.symptomId in monitoredIds) && s.severity in 1..5 }
        .groupBy({ it.first }, { it.second.severity })
        .mapValues { (_, feelings) -> feelings.max() }

private fun mergeSymptomIdsByDate(
    vararg sources: Map<String, List<Long>>
): Map<String, List<Long>> =
    sources
        .flatMap { it.entries }
        .groupBy({ it.key }, { it.value })
        .mapValues { (_, lists) -> lists.flatten().distinct() }
