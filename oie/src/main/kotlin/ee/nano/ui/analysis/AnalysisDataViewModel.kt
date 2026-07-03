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
import ee.nano.domain.model.HealthEvent
import ee.nano.domain.model.HealthEventAggregator
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.SymptomMark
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
    val showSumSeries: Boolean = true
)

class AnalysisDataViewModel(
    private val dao:          DiaryDao,
    private val repo:         OieRepository,
    private val profileStore: UserProfileStore
) : ViewModel() {

    private var externalSymptomMarks: List<SymptomMark> = emptyList()
    private var externalDiaryEntries: List<DiaryEntry>  = emptyList()
    private var externalAllergensByDate: Map<String, List<AllergenEvent>> = emptyMap()

    private var ownRemoteSymptomMarks:      List<SymptomMark>      = emptyList()
    private var ownRemoteMedicationEntries: List<MedicationEntry>  = emptyList()
    private var ownRemoteMedicationRecords: List<MedicationRecord> = emptyList()
    private var ownRemoteAllergensByDate: Map<String, List<AllergenEvent>> = emptyMap()

    private var externalMedicationEntries: List<MedicationEntry>  = emptyList()
    private var externalMedicationRecords: List<MedicationRecord> = emptyList()

    private var showOwnData: Boolean = true

    fun setShowOwnData(show: Boolean) {
        if (show == showOwnData) return
        showOwnData = show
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

    private val _csvExportEvent = MutableSharedFlow<String>(replay = 0)
    val csvExportEvent: SharedFlow<String> = _csvExportEvent.asSharedFlow()

    init {
        fetchData()
        loadAllSymptoms()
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
        _uiState.value = _uiState.value.copy(showSymptoms = !_uiState.value.showSymptoms)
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

    fun exportCsv(lang: AppLanguage = AppLanguage.ET) {
        val state = _uiState.value
        viewModelScope.launch {
            val csv = buildCsv(state, lang)
            _csvExportEvent.emit(csv)
        }
    }

    private val _monitoredSymptomId = MutableStateFlow<Long?>(null)
    val monitoredSymptomId: StateFlow<Long?> = _monitoredSymptomId.asStateFlow()

    fun setMonitoredSymptom(id: Long?) {
        if (_monitoredSymptomId.value == id) return
        _monitoredSymptomId.value = id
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
        allergensByDate: Map<String, List<AllergenEvent>> = emptyMap()
    ) {
        if (marks == externalSymptomMarks &&
            diaryEntries == externalDiaryEntries &&
            allergensByDate == externalAllergensByDate) return
        externalSymptomMarks = marks
        externalDiaryEntries = diaryEntries
        externalAllergensByDate = allergensByDate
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
        allergensByDate: Map<String, List<AllergenEvent>> = emptyMap()
    ) {
        if (marks == ownRemoteSymptomMarks &&
            medicationEntries == ownRemoteMedicationEntries &&
            medicationRecords == ownRemoteMedicationRecords &&
            allergensByDate == ownRemoteAllergensByDate) return
        ownRemoteSymptomMarks      = marks
        ownRemoteMedicationEntries = medicationEntries
        ownRemoteMedicationRecords = medicationRecords
        ownRemoteAllergensByDate = allergensByDate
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
                    try {
                        repo.getOieDataCustom(indicatorStr, range, state.selectedStation)
                    } catch (_: Exception) {
                        emptyList()
                    }
                }

                val effectiveShowOwnLocal = showOwnData && !isGuestMode
                val symId = _monitoredSymptomId.value
                val ownMarkedDates: Set<String> = if (effectiveShowOwnLocal) try {
                    if (symId != null) {
                        dao.getDatesWithSymptomInRange(symId, state.startDate, state.endDate).toSet()
                    } else {
                        dao.getMarkedDatesInRange(state.startDate, state.endDate).toSet()
                    }
                } catch (_: Exception) {
                    emptySet()
                } else emptySet()
                val childMarkDates = externalSymptomMarks
                    .filter { it.date in state.startDate..state.endDate }
                    .map    { it.date }
                    .toSet()
                val ownRemoteMarkDates = ownRemoteSymptomMarks
                    .filter { it.date in state.startDate..state.endDate }
                    .map    { it.date }
                    .toSet()
                val markedDates = ownMarkedDates + childMarkDates + ownRemoteMarkDates

                val ownDiaryEntries: List<DiaryEntry> = if (effectiveShowOwnLocal) try {
                    if (symId != null) {
                        dao.getEntriesWithSymptomInRange(symId, state.startDate, state.endDate)
                    } else {
                        dao.getEntriesInRange(state.startDate, state.endDate)
                    }
                } catch (_: Exception) {
                    emptyList()
                } else emptyList()
                val childDiaryEntries = externalDiaryEntries
                    .filter { it.date in state.startDate..state.endDate }
                val diaryEntries = ownDiaryEntries + childDiaryEntries
                val severityByDate: Map<String, Int> = diaryEntries
                    .groupBy { it.date }
                    .mapValues { (_, entries) -> entries.maxOf { it.overallSeverity } }

                val allSymptomDates = markedDates + severityByDate.keys

                val localAllergensByDate: Map<String, List<AllergenEvent>> = if (effectiveShowOwnLocal) try {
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
                val allergensByDate = mergeAllergensByDate(
                    localAllergensByDate,
                    externalAllergensByDate.filterKeys { it in state.startDate..state.endDate },
                    ownRemoteAllergensByDate.filterKeys { it in state.startDate..state.endDate }
                )
                val healthEventsByDate = HealthEventAggregator.build(
                    quickMarkDates = markedDates,
                    symptomSeverityByDate = severityByDate,
                    allergensByDate = allergensByDate
                )

                val localMedicationEntries = if (effectiveShowOwnLocal) {
                    try {
                        dao.getMedicationEntriesInRange(state.startDate, state.endDate)
                    } catch (_: Exception) { emptyList() }
                } else emptyList()
                val localMedicationRecords = if (effectiveShowOwnLocal) {
                    try {
                        dao.getAllMedicationsOnce().associateBy { it.id }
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
                        medicationName = record.name,
                        category       = record.category,
                        startDate      = entry.startDate,
                        endDate        = entry.endDate,
                        status         = entry.status
                    )
                }

                _uiState.value = _uiState.value.copy(
                    isLoading             = false,
                    measurements          = measurements,
                    symptomMarkedDates    = allSymptomDates,
                    symptomSeverityByDate = severityByDate,
                    healthEventsByDate    = healthEventsByDate,
                    medicationPeriods     = medicationPeriods
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = e.localizedMessage ?: "Tundmatu viga"
                )
            }
        }
    }

    private suspend fun buildCsv(state: AnalysisDataUiState, lang: AppLanguage = AppLanguage.ET): String {
        val selectedIndicators = OieIndicator.values()
            .filter { it.id in state.selectedIndicatorIds }
            .sortedBy { it.id }

        val byDate = mutableMapOf<String, MutableMap<Int, Float>>()
        state.measurements.forEach { m ->
            val date = m.measured.take(10)
            byDate.getOrPut(date) { mutableMapOf() }[m.indicator] = m.value.toFloatOrNull() ?: 0f
        }

        val yes = AppStrings.get("csv.yes", lang)
        val no  = AppStrings.get("csv.no", lang)

        val enesetunneMarks: Set<String> = try {
            dao.getMarkedDatesInRange(state.startDate, state.endDate).toSet()
        } catch (_: Exception) { emptySet() }

        val symptomsByDate: Map<String, List<String>> = try {
            val symptomRecords  = dao.getAllSymptomsOnce().associateBy { it.id }
            val diarySymptomsInRange = dao.getDiarySymptomsInRange(state.startDate, state.endDate)
            val entriesInRange  = dao.getEntriesInRange(state.startDate, state.endDate)
            val entryIdToDate   = entriesInRange.associate { it.id to it.date }
            diarySymptomsInRange
                .mapNotNull { ds ->
                    val date   = entryIdToDate[ds.diaryEntryId] ?: return@mapNotNull null
                    val record = symptomRecords[ds.symptomId]   ?: return@mapNotNull null
                    date to "${record.icon} ${AppStrings.translateSymptomName(record.nameEt, lang)}"
                }
                .groupBy({ it.first }, { it.second })
        } catch (_: Exception) { emptyMap() }

        val monitoredSymId = _monitoredSymptomId.value
        val enesetunneHeaderOverride: String? = if (monitoredSymId != null) {
            try {
                dao.getAllSymptomsOnce().find { it.id == monitoredSymId }
                    ?.let { "${it.icon} ${AppStrings.translateSymptomName(it.nameEt, lang)}" }
            } catch (_: Exception) { null }
        } else null

        val sb = StringBuilder()
        sb.append(AppStrings.get("csv.date_header", lang))
        selectedIndicators.forEach { ind -> sb.append(",").append(ind.displayName(lang)) }
        sb.append(",${AppStrings.get("csv.symptom_header", lang)}")
        val enesetunneHeader = enesetunneHeaderOverride ?: AppStrings.get("csv.enesetunne_header", lang)
        sb.append(",$enesetunneHeader")
        sb.append(",${AppStrings.get("csv.symptoms_detail_header", lang)}")
        sb.append(",${AppStrings.get("csv.allergens_header", lang)}")
        sb.append(",${AppStrings.get("csv.medication_header", lang)}\n")

        val allDates = (byDate.keys + state.healthEventsByDate.keys).sorted()
        allDates.forEach { date ->
            sb.append(DateUtils.isoToDisplay(date))
            selectedIndicators.forEach { ind ->
                val v = byDate[date]?.get(ind.id) ?: 0f
                sb.append(",").append(if (v == 0f) "" else "%.0f".format(v))
            }
            val symCell = when {
                date !in state.symptomMarkedDates                  -> no
                state.symptomSeverityByDate.containsKey(date)      ->
                    "$yes (${state.symptomSeverityByDate[date]}/10)"
                else                                               -> yes
            }
            sb.append(",").append(symCell)
            val enesetunneCell = if (date in enesetunneMarks) yes else no
            sb.append(",").append(enesetunneCell)
            val symptomsCell = symptomsByDate[date]?.distinct()?.joinToString("; ") ?: ""
            sb.append(",").append(symptomsCell)
            val allergenCell = state.healthEventsByDate[date]?.allergens
                .orEmpty()
                .distinctBy { it.name to it.severity }
                .joinToString("; ") { "${it.name} (${it.severity}/5)" }
            sb.append(",").append(allergenCell)
            val medNames = state.medicationPeriods
                .filter { it.coversDate(date) }
                .joinToString("; ") { it.medicationName }
            sb.append(",").append(medNames)
            sb.append("\n")
        }
        return sb.toString()
    }

}

private fun mergeAllergensByDate(
    vararg sources: Map<String, List<AllergenEvent>>
): Map<String, List<AllergenEvent>> =
    sources
        .flatMap { it.entries }
        .groupBy({ it.key }, { it.value })
        .mapValues { (_, lists) -> lists.flatten() }
