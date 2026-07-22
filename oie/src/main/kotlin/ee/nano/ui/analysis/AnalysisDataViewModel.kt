package ee.nano.ui.analysis

import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.OieRepository
import ee.nano.domain.model.DiaryEntry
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
import ee.nano.domain.enum.OieForecastLocation
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.enum.AnalysisViewMode
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieStation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AnalysisDataUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val measurements: List<OieMeasurement> = emptyList(),
    val selectedStation: OieStation = OieStation.DEFAULT,
    val selectedIndicatorIds: Set<Int> = OieIndicator.values().map { it.id }.toSet(),
    val startDate: String = DateUtils.daysAgo(13),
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
    private val forecastRepo: IOieForecastRepository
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

    private var ownRemoteSymptomMarks:      List<SymptomMark>      = emptyList()
    private var ownRemoteMedicationEntries: List<MedicationEntry>  = emptyList()
    private var ownRemoteMedicationRecords: List<MedicationRecord> = emptyList()
    private var ownRemoteAllergensByDate: Map<String, List<AllergenEvent>> = emptyMap()
    private var ownRemoteSymptomIdsByDate: Map<String, List<Long>> = emptyMap()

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
        _uiState.value = _uiState.value.copy(
            startDate = range.startIso ?: start,
            endDate = range.endIso ?: end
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
        selectedPersonNames: List<String> = listOf(AppStrings.get("child_filter.own", lang))
    ) {
        val state = _uiState.value
        viewModelScope.launch {
            val input = buildExportInput(state, currentMonitoredSymptomIds, lang, selectedPersonNames)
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

    private val _allSymptoms = MutableStateFlow<List<ee.nano.domain.model.SymptomRecord>>(emptyList())
    val allSymptoms: StateFlow<List<ee.nano.domain.model.SymptomRecord>> = _allSymptoms.asStateFlow()

    private fun loadAllSymptoms() {
        viewModelScope.launch {
            try { _allSymptoms.value = dao.getAllSymptomsOnce() } catch (_: Exception) {}
        }
    }

    fun setExternalSymptomData(
        marks: List<SymptomMark>,
        diaryEntries: List<DiaryEntry>,
        allergensByDate: Map<String, List<AllergenEvent>> = emptyMap(),
        symptomIdsByDate: Map<String, List<Long>> = emptyMap()
    ) {
        if (marks == externalSymptomMarks &&
            diaryEntries == externalDiaryEntries &&
            allergensByDate == externalAllergensByDate &&
            symptomIdsByDate == externalSymptomIdsByDate) return
        externalSymptomMarks = marks
        externalDiaryEntries = diaryEntries
        externalAllergensByDate = allergensByDate
        externalSymptomIdsByDate = symptomIdsByDate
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
        symptomIdsByDate: Map<String, List<Long>> = emptyMap()
    ) {
        if (marks == ownRemoteSymptomMarks &&
            medicationEntries == ownRemoteMedicationEntries &&
            medicationRecords == ownRemoteMedicationRecords &&
            allergensByDate == ownRemoteAllergensByDate &&
            symptomIdsByDate == ownRemoteSymptomIdsByDate) return
        ownRemoteSymptomMarks      = marks
        ownRemoteMedicationEntries = medicationEntries
        ownRemoteMedicationRecords = medicationRecords
        ownRemoteAllergensByDate = allergensByDate
        ownRemoteSymptomIdsByDate = symptomIdsByDate
        fetchData()
    }

    fun fetchData() {
        viewModelScope.launch {
            val state = _uiState.value
            _uiState.value = state.copy(isLoading = true, errorMessage = null)
            try {
                val range        = "${DateUtils.isoToApiFormat(state.startDate)},${DateUtils.isoToApiFormat(state.endDate)}"
                val indicatorStr = state.selectedIndicatorIds.sorted().joinToString(",")

                val measurements = if (state.selectedIndicatorIds.isEmpty()) {
                    emptyList()
                } else {
                    val today = DateUtils.today()
                    val rawMeasured = try {
                        repo.getOieDataCustom(indicatorStr, range, state.selectedStation)
                    } catch (_: Exception) {
                        emptyList()
                    }

                    val measured = rawMeasured.filterNot { 
                        val isPlaceholder = it.value == "0" || it.value == "Ei tuvastatud" || it.value.isBlank()
                        val date = it.measured.take(10)
                        isPlaceholder && date >= today
                    }
                    
                    val lastMeasured = lastMeasuredDate ?: measured
                        .filter { 
                            val isPlaceholder = it.value == "0" || it.value == "Ei tuvastatud"
                            val date = it.measured.take(10)
                            it.value.isNotBlank() && !(isPlaceholder && date >= today)
                        }
                        .maxOfOrNull { it.measured.take(10) }

                    val gapMeasurements = if (lastMeasured != null && lastMeasured < state.endDate) {
                        try {
                            val location = OieForecastLocation.fromStation(state.selectedStation)
                            val snapshot = forecastRepo.getLatestForecast(location.locationId)
                            val today = DateUtils.today()
                            val limitDate = if (state.endDate < today) state.endDate else today
                            val gapDays = snapshot?.days?.filter { it.date > lastMeasured && it.date <= limitDate } ?: emptyList()
                            
                            gapDays.flatMap { day ->
                                day.species.filter { s ->
                                    val indicatorId = speciesKeyToIndicatorId(s.speciesKey)
                                    s.isAvailable &&
                                        s.value != null &&
                                        indicatorId in FORECASTABLE_INDICATOR_IDS &&
                                        indicatorId in state.selectedIndicatorIds
                                }.map { s ->
                                    OieMeasurement(
                                        measured = "${day.date} 00:00:00",
                                        value = s.value.toString(),
                                        station = state.selectedStation.id,
                                        indicator = speciesKeyToIndicatorId(s.speciesKey),
                                        isForecast = true
                                    )
                                }
                            }
                        } catch (_: Exception) {
                            emptyList()
                        }
                    } else emptyList()
                    
                    (measured + gapMeasurements).sortedBy { it.measured }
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
                
                val childDiaryEntries = externalDiaryEntries
                    .filter { it.date in state.startDate..state.endDate }
                
                val diaryEntries = ownDiaryEntries + childDiaryEntries
                
                val specificIds = symptomIds.filter { it > 0 }
                val severityByDate: Map<String, Int> = if (symptomIds.isEmpty()) {
                    diaryEntries.groupBy { it.date }.mapValues { (_, entries) -> entries.maxOf { it.overallSeverity } }
                } else if (specificIds.isNotEmpty()) {
                    val entriesWithSymptoms = try {
                        dao.getEntriesWithSymptomsInRange(specificIds, state.startDate, state.endDate, activeTargetUid)
                    } catch (_: Exception) { emptyList() }
                    entriesWithSymptoms.groupBy { it.date }.mapValues { (_, entries) -> entries.maxOf { it.overallSeverity } }
                } else emptyMap()

                val localAllergensByDate: Map<String, List<AllergenEvent>> = if (shouldLoadLocalData && (symptomIds.isEmpty() || -1L in symptomIds)) try {
                    val entryIdToDate = ownDiaryEntries.associate { it.id to it.date }
                    dao.getAllergensInRange(state.startDate, state.endDate)
                        .mapNotNull { allergen ->
                            entryIdToDate[allergen.diaryEntryId]?.let { date ->
                                date to AllergenEvent(allergen.name, allergen.severity)
                            }
                        }
                        .groupBy({ it.first }, { it.second })
                } catch (_: Exception) {
                    emptyMap()
                } else emptyMap()

                val localSymptomIdsByDate: Map<String, List<Long>> = if (shouldLoadLocalData) try {
                    val diarySymptomsInRange = dao.getDiarySymptomsInRange(state.startDate, state.endDate, activeTargetUid)
                    val entryIdToDate   = ownDiaryEntries.associate { it.id to it.date }
                    diarySymptomsInRange
                        .filter { symptomIds.isEmpty() || it.symptomId in symptomIds }
                        .mapNotNull { ds ->
                            val date   = entryIdToDate[ds.diaryEntryId] ?: return@mapNotNull null
                            date to ds.symptomId
                        }
                        .groupBy({ it.first }, { it.second })
                } catch (_: Exception) {
                    emptyMap()
                } else emptyMap()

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

                val symptomRecords = try { dao.getAllSymptomsOnce().associateBy { it.id } } catch (_: Exception) { emptyMap() }
                val symptomsByDate = combinedSymptomIdsByDate.mapValues { (_, ids) ->
                    ids.mapNotNull { id -> symptomRecords[id]?.let { "${it.icon} ${it.nameEt}" } }.distinct()
                }

                val healthEventsByDate = HealthEventAggregator.build(
                    quickMarkDates = markedDates,
                    symptomSeverityByDate = severityByDate,
                    allergensByDate = allergensByDate,
                    symptomsByDate = symptomsByDate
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
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = e.localizedMessage ?: "Tundmatu viga"
                )
            }
        }
    }

    private suspend fun buildExportInput(
        state: AnalysisDataUiState,
        monitoredSymptomIds: Set<Long>,
        lang: AppLanguage,
        selectedPersonNames: List<String>
    ): ExportCsvUseCase.Input {
        val enesetunneMarks = state.symptomMarkedDates

        val activeSymptomIds = monitoredSymptomIds

        val symptomsByDate: Map<String, List<String>> = try {
            val symptomRecords  = dao.getAllSymptomsOnce().associateBy { it.id }
            val shouldLoadLocal = !isGuestMode && (showOwnData || activeTargetUid != null)
            val diarySymptomsInRange = if (shouldLoadLocal) {
                dao.getDiarySymptomsInRange(state.startDate, state.endDate, activeTargetUid)
            } else emptyList()
            val entriesInRange  = if (shouldLoadLocal) {
                dao.getEntriesInRange(state.startDate, state.endDate, activeTargetUid)
            } else emptyList()
            val entryIdToDate   = entriesInRange.associate { it.id to it.date }
            
            val allSymptomIdsByDate = mergeSymptomIdsByDate(
                diarySymptomsInRange.mapNotNull { ds -> entryIdToDate[ds.diaryEntryId]?.let { it to ds.symptomId } }
                    .filter { activeSymptomIds.isEmpty() || it.second in activeSymptomIds }
                    .groupBy({ it.first }, { it.second }),
                externalSymptomIdsByDate.filterKeys { it in state.startDate..state.endDate }
                    .mapValues { (_, ids) -> ids.filter { activeSymptomIds.isEmpty() || it in activeSymptomIds } },
                ownRemoteSymptomIdsByDate.filterKeys { it in state.startDate..state.endDate }
                    .mapValues { (_, ids) -> ids.filter { activeSymptomIds.isEmpty() || it in activeSymptomIds } }
            )
            
            allSymptomIdsByDate.mapValues { (_, ids) ->
                ids.mapNotNull { id -> 
                    symptomRecords[id]?.let { "${it.icon} ${AppStrings.translateSymptomName(it.nameEt, lang)}" }
                }.distinct()
            }
        } catch (_: Exception) { emptyMap() }

        val medicationTakenFacts = loadMedicationTakenFacts(state.startDate, state.endDate)
        val activePersonName = selectedPersonNames.firstOrNull()?.ifBlank { null }
            ?: AppStrings.get("child_filter.own", lang)
        val activePerson = PersonExportBlock(
            displayName = activePersonName,
            symptomMarkedDates = state.symptomMarkedDates,
            symptomSeverityByDate = state.symptomSeverityByDate,
            enesetunneMarkedDates = enesetunneMarks,
            symptomsByDate = symptomsByDate,
            allergensByDate = state.healthEventsByDate.mapValues { (_, event) -> event.allergens },
            medicationPeriods = state.medicationPeriods,
            medicationTakenLogs = medicationTakenFacts
        )
        val additionalPeople = selectedPersonNames.drop(1)
            .distinct()
            .map { PersonExportBlock(displayName = it) }
        val people = listOf(activePerson) + additionalPeople

        return ExportCsvUseCase.Input(
            measurements = state.measurements,
            selectedIndicatorIds = state.selectedIndicatorIds,
            symptomMarkedDates = state.symptomMarkedDates,
            symptomSeverityByDate = state.symptomSeverityByDate,
            medicationPeriods = state.medicationPeriods,
            enesetunneMarkedDates = enesetunneMarks,
            symptomsByDate = symptomsByDate,
            enesetunneHeaderOverride = null,
            dateRange = DateRange.of(state.startDate, state.endDate),
            stationName = state.selectedStation.name(lang),
            people = people,
            defaultPersonName = activePersonName
        )
    }

    private suspend fun loadMedicationTakenFacts(startDate: String, endDate: String): List<MedicationTakenFact> {
        val entries = try {
            dao.getMedicationEntriesInRange(startDate, endDate, activeTargetUid).associateBy { it.id }
        } catch (_: Exception) { emptyMap() }
        val records = try {
            dao.getAllMedicationsOnce(activeTargetUid).associateBy { it.id }
        } catch (_: Exception) { emptyMap() }
        return try {
            dao.getMedicationTakenLogsInRange(startDate, endDate, activeTargetUid).mapNotNull { log ->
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

    private fun speciesKeyToIndicatorId(key: String): Int = when (key.uppercase()) {
        "ALDER"      -> 51
        "BIRCH"      -> 48
        "GRASS"      -> 49
        "MUGWORT"    -> 57
        else         -> 0
    }

    private companion object {
        val FORECASTABLE_INDICATOR_IDS = setOf(51, 48, 49, 57)
    }

}

private fun mergeAllergensByDate(
    vararg sources: Map<String, List<AllergenEvent>>
): Map<String, List<AllergenEvent>> =
    sources
        .flatMap { it.entries }
        .groupBy({ it.key }, { it.value })
        .mapValues { (_, lists) -> lists.flatten() }

private fun mergeSymptomIdsByDate(
    vararg sources: Map<String, List<Long>>
): Map<String, List<Long>> =
    sources
        .flatMap { it.entries }
        .groupBy({ it.key }, { it.value })
        .mapValues { (_, lists) -> lists.flatten().distinct() }
