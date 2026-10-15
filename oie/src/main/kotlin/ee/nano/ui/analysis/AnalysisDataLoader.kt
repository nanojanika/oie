package ee.nano.ui.analysis

import ee.nano.util.DateUtils
import ee.nano.domain.model.statusOn
import ee.nano.analysis.AnalysisOrchestrator
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.HealthEvent
import ee.nano.domain.model.HealthEventAggregator
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.mergeMedicationLayers
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.usecase.GetMergedOieDataUseCase
import ee.nano.domain.model.symptomFeelingByDate
import ee.nano.ui.common.showsOwnRecords
import ee.nano.util.AppLog
import ee.nano.util.fallbackOnError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet

private const val TAG = "AnalysisDataViewModel"

internal class AnalysisDataLoader(
    private val orchestrator: AnalysisOrchestrator,
    private val uiState: MutableStateFlow<AnalysisDataUiState>,
    private val diaryEntries: IDiaryEntryRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val getMergedOieData: GetMergedOieDataUseCase,
    private val showOwnData: () -> Boolean,
    private val activeTargetUid: () -> String?,
    private val monitoredSymptomIds: () -> Set<Long>
) {

    private var externalSymptomMarks: List<SymptomMark> = emptyList()
    private var externalDiaryEntries: List<DiaryEntry>  = emptyList()
    private var externalAllergensByDate: Map<String, List<AllergenEvent>> = emptyMap()
    private var externalSymptomIdsByDate: Map<String, List<Long>> = emptyMap()
    private var externalDiarySymptomsByDate: Map<String, List<DiarySymptom>> = emptyMap()

    private var syncedSymptomRecords: List<SymptomRecord> = emptyList()

    private var ownRemoteSymptomMarks:      List<SymptomMark>      = emptyList()
    private var ownRemoteMedicationEntries: List<MedicationEntry>  = emptyList()
    private var ownRemoteMedicationRecords: List<MedicationRecord> = emptyList()
    private var ownRemoteAllergensByDate: Map<String, List<AllergenEvent>> = emptyMap()
    private var ownRemoteSymptomIdsByDate: Map<String, List<Long>> = emptyMap()
    private var ownRemoteDiarySymptomsByDate: Map<String, List<DiarySymptom>> = emptyMap()

    private var externalMedicationEntries: List<MedicationEntry>  = emptyList()
    private var externalMedicationRecords: List<MedicationRecord> = emptyList()

    fun setSyncedSymptomRecords(records: List<SymptomRecord>) {
        if (records == syncedSymptomRecords) return
        syncedSymptomRecords = records
        fetchData()
    }

    fun setExternalSymptomData(
        marks: List<SymptomMark>,
        entries: List<DiaryEntry>,
        allergensByDate: Map<String, List<AllergenEvent>> = emptyMap(),
        symptomIdsByDate: Map<String, List<Long>> = emptyMap(),
        diarySymptomsByDate: Map<String, List<DiarySymptom>> = emptyMap()
    ) {
        if (marks == externalSymptomMarks &&
            entries == externalDiaryEntries &&
            allergensByDate == externalAllergensByDate &&
            symptomIdsByDate == externalSymptomIdsByDate &&
            diarySymptomsByDate == externalDiarySymptomsByDate) return
        externalSymptomMarks = marks
        externalDiaryEntries = entries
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
        if (showsOwnRecords(showOwnData(), activeTargetUid())) fetchData()
    }

    fun clearOwnRemoteData() = setOwnRemoteData(
        marks               = emptyList(),
        medicationEntries   = emptyList(),
        medicationRecords   = emptyList(),
        allergensByDate     = emptyMap(),
        symptomIdsByDate    = emptyMap(),
        diarySymptomsByDate = emptyMap()
    )

    private var batching = false
    private var fetchPending = false

    fun batch(forceFetch: Boolean = false, block: () -> Unit) {
        batching = true
        fetchPending = forceFetch
        try {
            block()
        } finally {
            batching = false
        }
        if (fetchPending) fetchData()
    }

    fun fetchData() {
        if (batching) {
            fetchPending = true
            return
        }
        orchestrator.loadAnalysis {
            val state = uiState.updateAndGet { it.copy(isLoading = true, loadFailed = false) }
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

                val showOwn = showOwnData()
                val targetUid = activeTargetUid()
                val load = LoadInputs(
                    state,
                    shouldLoadLocalData = showOwn || targetUid != null,
                    includeOwnRemote = showsOwnRecords(showOwn, targetUid),
                    symptomIds = monitoredSymptomIds()
                )
                val markedDates = loadMarkedDates(load)
                val localDiary = loadLocalDiary(load)
                val symptomDays = mergeSymptomDays(load, markedDates, localDiary)
                val medicationPeriods = loadMedicationPeriods(load)

                uiState.update {
                    it.copy(
                        isLoading             = false,
                        measurements          = measurements,
                        symptomMarkedDates    = markedDates,
                        symptomSeverityByDate = symptomDays.severityByDate,
                        healthEventsByDate    = symptomDays.healthEventsByDate,
                        medicationPeriods     = medicationPeriods,
                        symptomIdsByDate      = symptomDays.symptomIdsByDate,
                        syncedSymptomRecords  = syncedSymptomRecords
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "analysis data load failed", e)
                uiState.update {
                    it.copy(
                        isLoading  = false,
                        loadFailed = true
                    )
                }
            }
        }
    }

    private class LoadInputs(
        val state: AnalysisDataUiState,
        val shouldLoadLocalData: Boolean,
        val includeOwnRemote: Boolean,
        val symptomIds: Set<Long>
    ) {
        val showQuickMarks = symptomIds.isEmpty() || MARKED_DAY_SYMPTOM_ID in symptomIds
        val range = state.startDate..state.endDate

        fun <T> ownRemote(data: T, empty: T): T = if (includeOwnRemote) data else empty
    }

    private class LocalDiary(
        val allergensByDate: Map<String, List<AllergenEvent>>,
        val diarySymptomsByDate: Map<String, List<DiarySymptom>>
    )

    private class SymptomDays(
        val severityByDate: Map<String, Int>,
        val symptomIdsByDate: Map<String, List<Long>>,
        val healthEventsByDate: Map<String, HealthEvent>
    )

    private suspend fun loadMarkedDates(load: LoadInputs): Set<String> {
        val state = load.state
        val ownMarkedDates: Set<String> = if (load.shouldLoadLocalData && load.showQuickMarks) fallbackOnError(emptySet(), "Own marked dates for the analysis") {
            dayMarks.getMarkedDatesInRange(state.startDate, state.endDate, activeTargetUid()).toSet()
        } else emptySet()

        val childMarkDates = if (load.showQuickMarks) {
            externalSymptomMarks
                .filter { it.date in load.range }
                .map    { it.date }
                .toSet()
        } else emptySet()

        val ownRemoteMarkDates = if (load.showQuickMarks && load.includeOwnRemote) {
            ownRemoteSymptomMarks
                .filter { it.date in load.range }
                .map    { it.date }
                .toSet()
        } else emptySet()
        return ownMarkedDates + childMarkDates + ownRemoteMarkDates
    }

    private suspend fun loadLocalDiary(load: LoadInputs): LocalDiary {
        val state = load.state
        val ownDiaryEntries: List<DiaryEntry> = if (load.shouldLoadLocalData) fallbackOnError(emptyList(), "Own diary entries for the analysis") {
            diaryEntries.getEntriesInRange(state.startDate, state.endDate, activeTargetUid())
        } else emptyList()

        val localAllergensByDate: Map<String, List<AllergenEvent>> = if (load.shouldLoadLocalData && load.showQuickMarks) fallbackOnError(emptyMap(), "Own allergens for the analysis") {
            val entryIdToDate = ownDiaryEntries.associate { it.id to it.date }
            diaryEntries.getAllergensInRange(state.startDate, state.endDate, activeTargetUid())
                .mapNotNull { allergen ->
                    entryIdToDate[allergen.diaryEntryId]?.let { date ->
                        date to AllergenEvent(allergen.name, allergen.severity)
                    }
                }
                .groupBy({ it.first }, { it.second })
        } else emptyMap()

        val localDiarySymptomsByDate: Map<String, List<DiarySymptom>> = if (load.shouldLoadLocalData) fallbackOnError(emptyMap(), "Own diary symptoms for the analysis") {
            val entryIdToDate = ownDiaryEntries.associate { it.id to it.date }
            diaryEntries.getDiarySymptomsInRange(state.startDate, state.endDate, activeTargetUid())
                .mapNotNull { ds -> entryIdToDate[ds.diaryEntryId]?.let { date -> date to ds } }
                .groupBy({ it.first }, { it.second })
        } else emptyMap()
        return LocalDiary(localAllergensByDate, localDiarySymptomsByDate)
    }

    private fun mergeSymptomDays(load: LoadInputs, markedDates: Set<String>, local: LocalDiary): SymptomDays {
        val symptomIds = load.symptomIds
        val localSymptomIdsByDate: Map<String, List<Long>> = local.diarySymptomsByDate
            .mapValues { (_, ds) -> ds.map { it.symptomId } }

        val severityByDate: Map<String, Int> = symptomFeelingByDate(
            listOf(
                local.diarySymptomsByDate,
                externalDiarySymptomsByDate.filterKeys { it in load.range },
                load.ownRemote(ownRemoteDiarySymptomsByDate, emptyMap()).filterKeys { it in load.range }
            ),
            symptomIds
        )

        val allergensByDate = if (load.showQuickMarks) mergeAllergensByDate(
            local.allergensByDate,
            externalAllergensByDate.filterKeys { it in load.range },
            load.ownRemote(ownRemoteAllergensByDate, emptyMap()).filterKeys { it in load.range }
        ) else emptyMap()

        val combinedSymptomIdsByDate = mergeSymptomIdsByDate(
            localSymptomIdsByDate,
            externalSymptomIdsByDate.filterKeys { it in load.range },
            load.ownRemote(ownRemoteSymptomIdsByDate, emptyMap()).filterKeys { it in load.range }
        )
            .mapValues { (_, ids) -> ids.filter { symptomIds.isEmpty() || it in symptomIds } }
            .filterValues { it.isNotEmpty() }

        val healthEventsByDate = HealthEventAggregator.build(
            quickMarkDates = markedDates,
            symptomSeverityByDate = severityByDate,
            allergensByDate = allergensByDate,
            symptomIdsByDate = combinedSymptomIdsByDate
        )
        return SymptomDays(severityByDate, combinedSymptomIdsByDate, healthEventsByDate)
    }

    private suspend fun loadMedicationPeriods(load: LoadInputs): List<MedicationPeriodDisplay> {
        val state = load.state
        val localMedicationEntries = if (load.shouldLoadLocalData) fallbackOnError(emptyList(), "Local medication courses for the analysis") {
            medications.getMedicationEntriesInRange(state.startDate, state.endDate, activeTargetUid())
        } else emptyList()
        val localMedicationRecords = if (load.shouldLoadLocalData) fallbackOnError(emptyMap(), "Local medication records for the analysis") {
            medications.getAllMedicationsOnce(activeTargetUid()).associateBy { it.id }
        } else emptyMap()
        fun inRange(entries: List<MedicationEntry>) = entries.filter {
            it.startDate <= state.endDate && (it.endDate == null || it.endDate >= state.startDate)
        }
        val mergedMedication = mergeMedicationLayers(
            MedicationLayer(localMedicationEntries, localMedicationRecords.values.toList()),
            MedicationLayer(
                inRange(load.ownRemote(ownRemoteMedicationEntries, emptyList())),
                load.ownRemote(ownRemoteMedicationRecords, emptyList())
            ),
            MedicationLayer(inRange(externalMedicationEntries), externalMedicationRecords)
        )
        val medicationRecords = mergedMedication.records.associateBy { it.id }
        val today = DateUtils.today()
        return mergedMedication.entries.mapNotNull { entry ->
            val record = medicationRecords[entry.medicationId] ?: return@mapNotNull null
            MedicationPeriodDisplay(
                medicationName       = record.name,
                isCustom             = record.isCustom,
                category             = record.category,
                startDate            = entry.startDate,
                endDate              = entry.endDate,
                status               = entry.statusOn(today),
                reminderType         = entry.reminderType,
                reminderIntervalDays = entry.reminderIntervalDays,
                reminderWeekdays     = entry.reminderWeekdays
            )
        }.sortedByDescending { it.startDate }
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
