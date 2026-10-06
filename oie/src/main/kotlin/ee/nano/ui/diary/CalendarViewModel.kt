package ee.nano.ui.diary

import ee.nano.util.DateUtils
import ee.nano.util.fallbackOnError
import ee.nano.domain.model.DayRecordMerge
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.usecase.MarkMedicationTakenUseCase
import ee.nano.domain.usecase.SaveDiaryEntryUseCase
import ee.nano.domain.usecase.SaveMedicationCourseUseCase
import ee.nano.domain.usecase.ToggleDayMarkUseCase
import ee.nano.domain.model.SyncedSymptomCatalogue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CalendarViewModel(
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val oieRepo: IOieRepository,
    private val reminderScheduler: IMedicationReminderScheduler,
    private val saveDiaryEntry: SaveDiaryEntryUseCase,
    private val toggleDayMark: ToggleDayMarkUseCase,
    private val saveMedicationCourse: SaveMedicationCourseUseCase,
    private val markTaken: MarkMedicationTakenUseCase,
    private val todayProvider: () -> String = DateUtils::today,
    private val dayCheckIntervalMillis: Long = DAY_CHECK_INTERVAL_MILLIS,
    private val profileStore: IUserProfileRepository
) : ViewModel() {

    private fun currentStationId(): Int = profileStore.getSelectedStation().id

    private var loadJob: Job? = null

    private var dayJob: Job? = null

    private val _calendarState = MutableStateFlow<CalendarUiState>(CalendarUiState.Loading)
    val calendarState: StateFlow<CalendarUiState> = _calendarState.asStateFlow()

    private val _selectedDay = MutableStateFlow<DiaryInitialData?>(null)
    val selectedDay: StateFlow<DiaryInitialData?> = _selectedDay.asStateFlow()

    val allSymptoms: StateFlow<List<SymptomRecord>> = symptomCatalog.getAllSymptoms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allCustomIcons: StateFlow<List<CustomIcon>> = symptomCatalog.getAllCustomIcons()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val session = CalendarSession(
        today = todayProvider,
        station = profileStore.getSelectedStation(),
        reloadCalendar = ::loadCalendar
    )

    private val medicationState = CalendarMedicationState(
        viewModelScope, session, medications, reminderScheduler, saveMedicationCourse, markTaken, profileStore, todayProvider,
        MedicationSync(
            onTakenToggled = { log, deletedId -> onMedicationTakenToggled?.invoke(log, deletedId) },
            onEntryInserted = { entry -> onMedicationEntryInserted?.invoke(entry) },
            onEntryUpdated = { entry -> onMedicationEntryUpdated?.invoke(entry) },
            onEntryDeleted = { id, targetUid -> onMedicationEntryDeleted?.invoke(id, targetUid) },
            onRecordInserted = { record -> onMedicationRecordInserted?.invoke(record) },
            onRecordUpdated = { record -> onMedicationRecordUpdated?.invoke(record) },
            onRecordDeleted = { id -> onMedicationRecordDeleted?.invoke(id) }
        ),
        onDayChanged = ::onDayChanged
    )

    val allMedications: StateFlow<List<MedicationRecord>> = medicationState.allMedications

    val activeMedicationEntries: StateFlow<List<MedicationEntry>> = medicationState.activeMedicationEntries

    val allMedicationEntries: StateFlow<List<MedicationEntry>> = medicationState.allMedicationEntries

    val takenEntryIdsToday: StateFlow<Set<Long>> = medicationState.takenEntryIdsToday

    val currentDay: StateFlow<String> = medicationState.currentDay

    var onMedicationTakenToggled: ((MedicationTakenLog?, Long?) -> Unit)? = null

    var onMedicationEntryInserted: ((MedicationEntry) -> Unit)? = null
    var onMedicationEntryUpdated: ((MedicationEntry) -> Unit)? = null
    var onMedicationEntryDeleted: ((Long, String?) -> Unit)? = null
    var onMedicationRecordInserted: ((MedicationRecord) -> Unit)? = null
    var onMedicationRecordUpdated: ((MedicationRecord) -> Unit)? = null
    var onMedicationRecordDeleted: ((Long) -> Unit)? = null
    var onDiaryEntrySaved: ((DiaryEntry, List<DiarySymptom>, List<AllergenEntry>) -> Unit)? = null
    var onDiaryEntryDeleted: ((Long) -> Unit)? = null
    var onQuickMarkInserted: ((QuickMark) -> Unit)? = null

    var onQuickMarkCorrected: ((QuickMark) -> Unit)? = null
    var onQuickMarkDeleted: ((Long) -> Unit)? = null

    var onPendingRemoteCleanup: (() -> Unit)? = null

    fun setActiveTargetUid(uid: String?, name: String? = null): Unit = session.setActiveTarget(uid, name) {
        dayJob?.cancel()
        _selectedDay.value = null
    }

    fun setSelectedStation(station: OieStation): Unit = session.setStation(station)

    fun setExternalMedicationData(entries: List<MedicationEntry>, records: List<MedicationRecord>): Unit =
        medicationState.setExternalMedicationData(entries, records)

    private fun dayLock(date: String, targetUid: String?): Mutex = Companion.dayLock(date, targetUid)

    private val _monitoredSymptomIds = MutableStateFlow<Set<Long>>(emptySet())
    val monitoredSymptomIds: StateFlow<Set<Long>> = _monitoredSymptomIds.asStateFlow()

    fun setMonitoredSymptomIds(ids: Set<Long>) {
        if (_monitoredSymptomIds.value == ids) return
        _monitoredSymptomIds.value = ids
        loadCalendar()
    }

    var onSymptomMarkToggled: ((SymptomMark?, Long?) -> Unit)? = null

    private val monthGrid = CalendarMonthGrid(
        today = { currentDay.value }, diaryEntries, symptomCatalog, dayMarks, medications, oieRepo,
        monitoredSymptomIds = { _monitoredSymptomIds.value },
        externalMedicationEntries = { medicationState.externalMedicationEntries },
        externalMedicationRecords = { medicationState.externalMedicationRecords }
    )

    private val dayMarkWrites = ToggleDayMarkUseCase.Writes(
        currentStationId = ::currentStationId,
        onDiaryEntrySaved = { entry, symptoms, allergens -> onDiaryEntrySaved?.invoke(entry, symptoms, allergens) },
        onDiaryEntryDeleted = { id -> onDiaryEntryDeleted?.invoke(id) },
        onSymptomMarkToggled = { mark, deletedId -> onSymptomMarkToggled?.invoke(mark, deletedId) }
    )

    private val dayMarkState = CalendarDayMarkState(
        viewModelScope, session, monthGrid, diaryEntries, dayMarks, toggleDayMark, ::dayLock, _selectedDay,
        monitoredSymptomIds = { _monitoredSymptomIds.value },
        writes = dayMarkWrites,
        quickMarkSync = QuickMarkSync(
            onInserted = { mark -> onQuickMarkInserted?.invoke(mark) },
            onCorrected = { mark -> onQuickMarkCorrected?.invoke(mark) },
            onDeleted = { id -> onQuickMarkDeleted?.invoke(id) }
        )
    )

    val localQuickMarkIds: StateFlow<Set<Long>> = dayMarkState.localQuickMarkIds

    val symptomMarkedDates: StateFlow<Set<String>> = dayMarkState.symptomMarkedDates

    val localSymptomMarks: StateFlow<List<SymptomMark>> = dayMarkState.localSymptomMarks

    val localEntryMarkDates: StateFlow<Set<String>> = dayMarkState.localEntryMarkDates

    init {
        loadCalendar()
        viewModelScope.launch { medicationState.refreshTakenToday() }

        viewModelScope.launch {
            while (true) {
                delay(dayCheckIntervalMillis)
                updateCurrentDayIfNeeded()
            }
        }
    }

    private fun onDayChanged(previous: String, today: String) {
        session.dayChanged(previous, today)
        viewModelScope.launch { medicationState.refreshTakenToday() }
    }

    fun navigateMonth(delta: Int): Unit = session.navigateMonth(delta)

    fun navigateToMonth(year: Int, month: Int): Unit = session.navigateToMonth(year, month)

    fun selectDay(dateStr: String, synced: SyncedDayRows? = null) {
        dayJob?.cancel()
        val targetUid = session.activeTargetUid
        val rows = synced?.takeIf { it.ownerUid == targetUid }
        val remoteDiaryDetails = rows?.diaryDetails.orEmpty()
        val remoteQuickMarks = rows?.quickMarks.orEmpty()
        val remoteMedicationEntries = rows?.medicationEntries.orEmpty()
        val remoteMedicationRecords = rows?.medicationRecords.orEmpty()
        dayJob = viewModelScope.launch {
            val remoteDetail = remoteDiaryDetails.firstOrNull { it.entry.date == dateStr }
            val localEntry = diaryEntries.getEntriesForDate(dateStr, targetUid).firstOrNull()
            val existingEntry = localEntry ?: remoteDetail?.entry

            val showsRemote = remoteDetail != null && (localEntry == null || localEntry.id == remoteDetail.entry.id)
            val catalogue = if (showsRemote) SyncedSymptomCatalogue(symptomCatalog.getAllSymptomsOnce(), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID) else null
            val selectedSymptoms: Map<Long, Int?> = when {
                showsRemote && remoteDetail != null && catalogue != null ->
                    catalogue.symptomsOf(remoteDetail)
                        .groupBy({ it.symptomId }, { it.severity })
                        .mapValues { (_, feelings) -> feelings.reduce(DayRecordMerge::severity) }
                localEntry != null ->
                    diaryEntries.getDiarySymptomsForEntry(localEntry.id).associate { it.symptomId to it.severity }
                else -> emptyMap()
            }

            val allergens = when {
                remoteDetail != null && (localEntry == null || localEntry.id == remoteDetail.entry.id) ->
                    remoteDetail.allergens
                localEntry != null ->
                    diaryEntries.getAllergensForEntryOnce(localEntry.id)
                else -> emptyList()
            }

            val localQuickMarks = dayMarks.getQuickMarksForDate(dateStr, targetUid)
            val quickMarks = (localQuickMarks + remoteQuickMarks.filter { it.date == dateStr })
                .distinctBy { it.id }

            val localMedicationEntries =
                fallbackOnError(emptyList()) { medications.getMedicationEntriesForDate(dateStr, targetUid) }
            val medicationEntries = (localMedicationEntries + remoteMedicationEntries)
                .filter { it.isActiveOnDate(dateStr) }
                .distinctBy { it.id }
            val medicationRecords =
                fallbackOnError(emptyMap()) { medications.getAllMedicationsOnce(targetUid).associateBy { it.id } } +
                    remoteMedicationRecords.associateBy { it.id }
            val activeMedications = medicationEntries.mapNotNull { entry ->
                val record = medicationRecords[entry.medicationId] ?: return@mapNotNull null
                MedicationDayInfo(
                    entryId  = entry.id,
                    category = record.category,
                    status   = entry.status,
                    name     = record.name,
                    isCustom = record.isCustom
                )
            }

            ensureActive()
            _selectedDay.value = DiaryInitialData(
                dateStr                = dateStr,
                displayDate            = DateUtils.formatDisplayDate(dateStr),
                existingEntry          = existingEntry,
                initialSelectedSymptoms = selectedSymptoms,
                initialAllergens       = allergens,
                oieSummary          = monthGrid.oieForDay(dateStr, session.station),
                quickMarks             = quickMarks,
                activeMedications      = activeMedications,
                stationId              = existingEntry?.stationId ?: currentStationId(),
                syncedSymptomRecords   = catalogue?.addedRecords.orEmpty()
            )
        }
    }

    fun dismissDay() {
        dayJob?.cancel()
        _selectedDay.value = null
    }

    fun addCustomSymptom(nameEt: String, icon: String) {
        viewModelScope.launch {
            symptomCatalog.insertSymptom(SymptomRecord(nameEt = nameEt, icon = icon, isCustom = true))
        }
    }

    fun addCustomIcon(icon: String) {
        viewModelScope.launch {
            symptomCatalog.insertCustomIcon(CustomIcon(icon = icon))
        }
    }

    fun insertMedicationEntry(entry: MedicationEntry, record: MedicationRecord? = null): Unit =
        medicationState.insertMedicationEntry(entry, record)

    fun updateMedicationEntry(edited: MedicationEntry): Unit = medicationState.updateMedicationEntry(edited)

    fun deleteMedicationEntry(entry: MedicationEntry): Unit = medicationState.deleteMedicationEntry(entry)

    fun deleteMedicationEntryLocal(id: Long): Unit = medicationState.deleteMedicationEntryLocal(id)

    fun insertMedicationRecord(medication: MedicationRecord): Unit = medicationState.insertMedicationRecord(medication)

    fun updateMedicationRecord(record: MedicationRecord): Unit = medicationState.updateMedicationRecord(record)

    fun deleteMedicationRecord(record: MedicationRecord): Unit = medicationState.deleteMedicationRecord(record)

    fun markMedicationTaken(entryId: Long, date: String = currentDay.value): Unit = medicationState.markMedicationTaken(entryId, date)

    fun unmarkMedicationTaken(entryId: Long, date: String = currentDay.value): Unit = medicationState.unmarkMedicationTaken(entryId, date)

    fun deleteAllTakenLogsInRange(entryId: Long, startDate: String, endDate: String): Unit =
        medicationState.deleteAllTakenLogsInRange(entryId, startDate, endDate)

    suspend fun loadTakenLogsForEntryInRange(entryId: Long, startDate: String, endDate: String): List<MedicationTakenLog> =
        medicationState.loadTakenLogsForEntryInRange(entryId, startDate, endDate)

    suspend fun loadTakenLogsForDate(date: String): List<MedicationTakenLog> = medicationState.loadTakenLogsForDate(date)

    suspend fun loadTakenLogsInRange(startDate: String, endDate: String): List<MedicationTakenLog> =
        medicationState.loadTakenLogsInRange(startDate, endDate)

    fun markRemoteEntryTakenToday(remoteEntryId: Long, takenByUid: String? = null, date: String = currentDay.value): Unit =
        medicationState.markRemoteEntryTakenToday(remoteEntryId, takenByUid, date)

    fun unmarkRemoteEntryTakenToday(remoteEntryId: Long, remoteLogId: Long, date: String = currentDay.value): Unit =
        medicationState.unmarkRemoteEntryTakenToday(remoteEntryId, remoteLogId, date)

    internal fun updateCurrentDayIfNeeded(): Boolean = medicationState.updateCurrentDayIfNeeded()

    fun updateSymptomRecord(record: SymptomRecord) {
        viewModelScope.launch {
            symptomCatalog.updateSymptom(record)
        }
    }

    fun deleteSymptomRecord(record: SymptomRecord) {
        viewModelScope.launch {
            symptomCatalog.deleteSymptomWithJunctions(record)
        }
    }

    fun insertQuickMark(date: String, timeSlot: TimeSlot, hour: Int?, icon: String, stationId: Int): Unit =
        dayMarkState.insertQuickMark(date, timeSlot, hour, icon, stationId)

    fun updateQuickMark(mark: QuickMark): Unit = dayMarkState.updateQuickMark(mark)

    fun deleteQuickMark(mark: QuickMark): Unit = dayMarkState.deleteQuickMark(mark)

    fun toggleSymptomMark(dateStr: String, note: String = ""): Unit = dayMarkState.toggleSymptomMark(dateStr, note)

    fun markDay(dateStr: String, note: String = ""): Unit = dayMarkState.markDay(dateStr, note)

    fun removeSymptomMark(dateStr: String, markId: Long): Unit = dayMarkState.removeSymptomMark(dateStr, markId)

    fun removeEntryDayMark(dateStr: String, entryId: Long): Unit = dayMarkState.removeEntryDayMark(dateStr, entryId)

    fun updateSymptomMarkNote(
        dateStr: String,
        note: String,
        stationId: Int,
        ref: DayMarkRef? = null,
        onApplied: (Boolean) -> Unit = {}
    ): Unit = dayMarkState.updateSymptomMarkNote(dateStr, note, stationId, ref, onApplied)

    fun saveEntry(
        dateStr:          String,
        existingEntry:    DiaryEntry?,
        timeSlot:         TimeSlot,
        hour:             Int?,
        overallSeverity:  Int,
        notes:            String,
        selectedSymptoms: Map<Long, Int?>,
        allergens:        List<AllergenEntry>,
        stationId:        Int,
        syncedSymptomRecords: List<SymptomRecord> = emptyList()
    ) {
        viewModelScope.launch {
            val targetUid = session.activeTargetUid
            dayLock(dateStr, targetUid).withLock {
                val form = SaveDiaryEntryUseCase.EntryForm(dateStr, existingEntry, timeSlot, hour, overallSeverity, notes,
                    selectedSymptoms, allergens, stationId, targetUid)
                saveDiaryEntry(
                    form,
                    syncedSymptomRecords,
                    onSymptomCreated = { createdSymptomRecords[it.id] = it },
                    onSaved = { entry, symptoms, allergenRows -> onDiaryEntrySaved?.invoke(entry, symptoms, allergenRows) },
                    onCleanupQueued = { onPendingRemoteCleanup?.invoke() }
                )
                _selectedDay.value = null
                loadCalendar()
            }
        }
    }

    private val createdSymptomRecords = mutableMapOf<Long, SymptomRecord>()

    fun symptomRecordsFor(ids: Set<Long>): List<SymptomRecord> =
        (allSymptoms.value + createdSymptomRecords.values).filter { it.id in ids }.distinctBy { it.id }

    fun deleteEntry(entry: DiaryEntry) {
        viewModelScope.launch {
            diaryEntries.deleteEntry(entry)
            onDiaryEntryDeleted?.invoke(entry.id)
            _selectedDay.value = null
            loadCalendar()
        }
    }

    private fun loadCalendar() {
        if (updateCurrentDayIfNeeded()) return
        loadJob?.cancel()
        val shown = session.shownMonth()
        loadJob = viewModelScope.launch {
            _calendarState.value = CalendarUiState.Loading

            val oieForMonth = monthGrid.loadOieForMonth(shown)
            refreshOpenDayOie(shown)
            medicationState.syncMedicationStatuses()

            val datesWithEntries = fallbackOnError(emptyList()) { diaryEntries.getDatesWithEntries(shown.key, shown.targetUid) }.toSet()
            val monthQuickMarks = fallbackOnError(emptyList()) { dayMarks.getQuickMarksForMonth(shown.key, shown.targetUid) }
            dayMarkState.publishLocalQuickMarks(monthQuickMarks)
            val quickMarksByDate = monthQuickMarks
                .groupBy { it.date }
                .mapValues { (_, marks) -> marks.map { it.icon } }
            val symptomMarks = monthGrid.loadSymptomMarksForMonth(shown)
            val symptomIconsByDate = monthGrid.loadSymptomIconsByDate(shown)
            val medicationData = monthGrid.loadMedicationDataForMonth(shown)
            medicationState.refreshMedicationLists()

            dayMarkState.publishSymptomMarks(symptomMarks)

            val days = monthGrid.buildCalendarDays(
                shown,
                oieForMonth,
                datesWithEntries,
                quickMarksByDate,
                symptomIconsByDate,
                medicationData.entries,
                medicationData.records
            )
            _calendarState.value = CalendarUiState.Ready(
                year       = shown.month.year,
                month      = shown.month.monthValue,
                monthLabel = DateUtils.formatMonthLabel(shown.month.year, shown.month.monthValue),
                days       = days
            )
        }
    }

    private fun refreshOpenDayOie(shown: ShownMonth) {
        val open = _selectedDay.value ?: return
        if (open.dateStr.take(7) != shown.key) return
        val summary = monthGrid.oieForDay(open.dateStr, shown.station)
        if (summary != open.oieSummary) _selectedDay.value = open.copy(oieSummary = summary)
    }

    companion object {
        const val DAY_CHECK_INTERVAL_MILLIS = 60_000L

        private val dayLocks = mutableMapOf<String, Mutex>()

        private fun dayLock(date: String, targetUid: String?): Mutex =
            synchronized(dayLocks) { dayLocks.getOrPut("${targetUid.orEmpty()}|$date") { Mutex() } }

        fun resolveTakenEntryIds(
            logs: List<MedicationTakenLog>,
            entries: List<MedicationEntry>,
            date: String
        ): Set<Long> {
            return logs.filter { it.date == date }.map { log ->
                val matchingEntry = entries.find { medicationLogMatchesEntry(log, it) }
                matchingEntry?.id ?: log.medicationEntryId
            }.toSet()
        }

        fun medicationLogMatchesEntry(log: MedicationTakenLog, entry: MedicationEntry): Boolean {
            return log.medicationEntryId == entry.id ||
                    (entry.remoteId != null && log.medicationEntryId == entry.remoteId)
        }

        fun canonicalMedicationEntryId(localId: Long, adoptedEntries: List<MedicationEntry>): Long {
            return adoptedEntries.find { it.id == localId }?.remoteId ?: localId
        }
    }
}
