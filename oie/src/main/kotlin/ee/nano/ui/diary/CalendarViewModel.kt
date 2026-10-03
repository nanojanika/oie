package ee.nano.ui.diary

import ee.nano.util.DateUtils
import ee.nano.domain.model.DayRecordMerge
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.newRecordId
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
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
import ee.nano.ui.analysis.SyncedSymptomCatalogue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ee.nano.util.AppLog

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
    private val dayCheckIntervalMillis: Long = 60_000L,
    private val profileStore: IUserProfileRepository
) : ViewModel() {

    private fun currentStationId(): Int = profileStore.getSelectedStation().id

    private val _calendarState = MutableStateFlow<CalendarUiState>(CalendarUiState.Loading)
    val calendarState: StateFlow<CalendarUiState> = _calendarState

    private val _selectedDay = MutableStateFlow<DiaryInitialData?>(null)
    val selectedDay: StateFlow<DiaryInitialData?> = _selectedDay

    val allSymptoms: StateFlow<List<SymptomRecord>> = symptomCatalog.getAllSymptoms()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val allCustomIcons: StateFlow<List<CustomIcon>> = symptomCatalog.getAllCustomIcons()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val session = CalendarSession(reloadCalendar = ::loadCalendar)

    @OptIn(ExperimentalCoroutinesApi::class)
    val allMedications: StateFlow<List<MedicationRecord>> = session.activeTargetUidFlow
        .flatMapLatest { uid -> medications.getAllMedications(uid) }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _activeMedicationEntries = MutableStateFlow<List<MedicationEntry>>(emptyList())
    val activeMedicationEntries: StateFlow<List<MedicationEntry>> = _activeMedicationEntries

    private val _allMedicationEntries = MutableStateFlow<List<MedicationEntry>>(emptyList())
    val allMedicationEntries: StateFlow<List<MedicationEntry>> = _allMedicationEntries

    private val _takenEntryIdsToday = MutableStateFlow<Set<Long>>(emptySet())
    val takenEntryIdsToday: StateFlow<Set<Long>> = _takenEntryIdsToday

    private val _currentDay = MutableStateFlow(todayProvider())
    val currentDay: StateFlow<String> = _currentDay.asStateFlow()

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

    fun setActiveTargetUid(uid: String?, name: String? = null) = session.setActiveTarget(uid, name) { _selectedDay.value = null }

    private val _externalMedicationEntries = MutableStateFlow<List<MedicationEntry>>(emptyList())
    private val _externalMedicationRecords = MutableStateFlow<List<MedicationRecord>>(emptyList())

    fun setExternalMedicationData(entries: List<MedicationEntry>, records: List<MedicationRecord>) {
        if (_externalMedicationEntries.value == entries && _externalMedicationRecords.value == records) return
        _externalMedicationEntries.value = entries
        _externalMedicationRecords.value = records
        loadCalendar()
    }

    private val _localQuickMarkIds = MutableStateFlow<Set<Long>>(emptySet())
    val localQuickMarkIds: StateFlow<Set<Long>> = _localQuickMarkIds

    private val _symptomMarkedDates = MutableStateFlow<Set<String>>(emptySet())
    val symptomMarkedDates: StateFlow<Set<String>> = _symptomMarkedDates

    private val _localSymptomMarks = MutableStateFlow<List<SymptomMark>>(emptyList())
    val localSymptomMarks: StateFlow<List<SymptomMark>> = _localSymptomMarks

    private val _localEntryMarkDates = MutableStateFlow<Set<String>>(emptySet())
    val localEntryMarkDates: StateFlow<Set<String>> = _localEntryMarkDates

    private fun dayLock(date: String, targetUid: String?): Mutex = Companion.dayLock(date, targetUid)

    private val _monitoredSymptomIds = MutableStateFlow<Set<Long>>(emptySet())
    val monitoredSymptomIds: StateFlow<Set<Long>> = _monitoredSymptomIds

    fun setMonitoredSymptomIds(ids: Set<Long>) {
        if (_monitoredSymptomIds.value == ids) return
        _monitoredSymptomIds.value = ids
        loadCalendar()
    }

    var onSymptomMarkToggled: ((SymptomMark?, Long?) -> Unit)? = null

    var onRemoteSymptomMarkDelete: ((Long) -> Unit)? = null

    private val monthGrid = CalendarMonthGrid(
        session, diaryEntries, symptomCatalog, dayMarks, medications, oieRepo,
        monitoredSymptomIds = { _monitoredSymptomIds.value },
        externalMedicationEntries = { _externalMedicationEntries.value },
        externalMedicationRecords = { _externalMedicationRecords.value }
    )

    init {
        loadCalendar()
        viewModelScope.launch { refreshTakenToday() }

        viewModelScope.launch {
            while (true) {
                delay(dayCheckIntervalMillis)
                if (updateCurrentDayIfNeeded()) {
                    loadCalendar()
                    refreshTakenToday()
                }
            }
        }
    }

    fun navigateMonth(delta: Int) = session.navigateMonth(delta)

    fun navigateToMonth(year: Int, month: Int) = session.navigateToMonth(year, month)

    fun selectDay(
        dateStr: String,
        remoteDiaryDetails: List<DiaryEntryWithDetails> = emptyList(),
        remoteQuickMarks: List<QuickMark> = emptyList(),
        remoteMedicationEntries: List<MedicationEntry> = emptyList(),
        remoteMedicationRecords: List<MedicationRecord> = emptyList()
    ) {
        viewModelScope.launch {
            val remoteDetail = remoteDiaryDetails.firstOrNull { it.entry.date == dateStr }
            val localEntry = diaryEntries.getEntriesForDate(dateStr, session.activeTargetUid).firstOrNull()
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

            val oieForDay = monthGrid.oieForDay(dateStr)

            val localQuickMarks = dayMarks.getQuickMarksForDate(dateStr, session.activeTargetUid)
            val quickMarks = (localQuickMarks + remoteQuickMarks.filter { it.date == dateStr })
                .distinctBy { it.id }

            val localMedicationEntries =
                try { medications.getMedicationEntriesForDate(dateStr, session.activeTargetUid) } catch (_: Exception) { emptyList() }
            val medicationEntries = (localMedicationEntries + remoteMedicationEntries)
                .filter { it.isActiveOnDate(dateStr) }
                .distinctBy { it.id }
            val medicationRecords =
                (try { medications.getAllMedicationsOnce(session.activeTargetUid).associateBy { it.id } } catch (_: Exception) { emptyMap() }) +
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

            _selectedDay.value = DiaryInitialData(
                dateStr                = dateStr,
                displayDate            = DateUtils.formatDisplayDate(dateStr),
                existingEntry          = existingEntry,
                initialSelectedSymptoms = selectedSymptoms,
                initialAllergens       = allergens,
                oieSummary          = oieForDay,
                quickMarks             = quickMarks,
                activeMedications      = activeMedications,
                stationId              = existingEntry?.stationId ?: currentStationId(),
                syncedSymptomRecords   = catalogue?.addedRecords.orEmpty()
            )
        }
    }

    fun dismissDay() {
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

    fun insertMedicationEntry(entry: MedicationEntry, record: MedicationRecord? = null) {
        viewModelScope.launch {
            try {
                saveNewMedicationEntry(entry, record)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w("CalendarViewModel", "insertMedicationEntry failed", e)
            }
        }
    }

    private suspend fun saveNewMedicationEntry(requested: MedicationEntry, record: MedicationRecord?) {
        saveMedicationCourse(
            requested,
            record,
            session.activeTargetUid,
            personName = { session.activeTargetName ?: profileStore.get().nickname },
            onUpdated = { onMedicationEntryUpdated?.invoke(it) },
            onInserted = { onMedicationEntryInserted?.invoke(it) }
        )
        loadCalendar()
        refreshActiveMedicationEntries()
        refreshAllMedicationEntries()
    }

    fun updateMedicationEntry(edited: MedicationEntry) {
        viewModelScope.launch {
            val stored = medications.getMedicationEntry(edited.id)
            val entry = edited.copy(remoteId = edited.remoteId ?: stored?.remoteId)
            medications.updateMedicationEntry(entry)
            reminderScheduler.cancelReminder(stored ?: entry)
            if (entry.reminderEnabled) {
                val record = medications.getAllMedicationsOnce(session.activeTargetUid).find { it.id == entry.medicationId }
                val personName = session.activeTargetName ?: profileStore.get().nickname
                reminderScheduler.scheduleReminder(
                    entry, record?.name ?: "", personName, isCustom = record?.isCustom == true
                )
            }
            onMedicationEntryUpdated?.invoke(entry)
            loadCalendar()
            refreshActiveMedicationEntries()
            refreshAllMedicationEntries()
        }
    }

    fun deleteMedicationEntry(entry: MedicationEntry) {
        viewModelScope.launch {
            medications.deleteMedicationEntry(entry)
            reminderScheduler.cancelReminder(entry)
            onMedicationEntryDeleted?.invoke(entry.remoteId ?: entry.id, entry.targetUid)
            loadCalendar()
            refreshActiveMedicationEntries()
            refreshAllMedicationEntries()
        }
    }

    fun deleteMedicationEntryLocal(id: Long) {
        viewModelScope.launch {
            val stored = medications.getMedicationEntry(id)
            medications.deleteMedicationEntryById(id)
            if (stored != null) {
                reminderScheduler.cancelReminder(stored)
            } else {
                reminderScheduler.cancelReminder(id, null)
            }
            loadCalendar()
            refreshActiveMedicationEntries()
            refreshAllMedicationEntries()
        }
    }

    fun insertMedicationRecord(medication: MedicationRecord) {
        viewModelScope.launch {
            val tagged = medication.copy(targetUid = session.activeTargetUid)
            val existing = medications.getMedicationByName(tagged.name, tagged.targetUid)
            if (existing != null) {
                val updated = tagged.copy(id = existing.id)
                medications.updateMedication(updated)
                onMedicationRecordInserted?.invoke(updated)
            } else {
                val newRecord = if (tagged.id == 0L) tagged.copy(id = newRecordId()) else tagged
                onMedicationRecordInserted?.invoke(medications.insertMedicationWithFreshId(newRecord))
            }
        }
    }

    fun updateMedicationRecord(record: MedicationRecord) {
        viewModelScope.launch {
            val tagged = record.copy(targetUid = session.activeTargetUid)
            medications.updateMedication(tagged)
            onMedicationRecordUpdated?.invoke(tagged)
        }
    }

    fun deleteMedicationRecord(record: MedicationRecord) {
        viewModelScope.launch {
            val entries = try { medications.getActiveMedicationEntries() } catch (_: Exception) { emptyList() }
            entries.filter { it.medicationId == record.id }.forEach { entry ->
                reminderScheduler.cancelReminder(entry)
            }
            medications.deleteMedication(record)
            onMedicationRecordDeleted?.invoke(record.id)
            loadCalendar()
            refreshActiveMedicationEntries()
            refreshAllMedicationEntries()
        }
    }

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

    fun markMedicationTaken(entryId: Long, date: String = currentDay.value) {
        viewModelScope.launch {
            if (date == currentDay.value) updateCurrentDayIfNeeded()
            markTaken(
                entryId,
                date,
                session.activeTargetUid,
                takenByUid = { profileStore.get().firebaseUid },
                onTaken = { log -> onMedicationTakenToggled?.invoke(log, null) },
                onCourseCompleted = { loadCalendar() }
            )
            if (date == currentDay.value) refreshTakenToday()
        }
    }

    fun unmarkMedicationTaken(entryId: Long, date: String = currentDay.value) {
        viewModelScope.launch {
            if (date == currentDay.value) updateCurrentDayIfNeeded()
            val existing = medications.getMedicationTakenLogForDate(entryId, date, session.activeTargetUid)
            if (existing != null) {
                medications.deleteMedicationTakenLog(existing)
                val entry = medications.getMedicationEntry(entryId)
                emitRemoteTakenDeletes(entry?.remoteId ?: entryId, date, existing.id)
            }
            if (date == currentDay.value) refreshTakenToday()
        }
    }

    fun deleteAllTakenLogsInRange(entryId: Long, startDate: String, endDate: String) {
        viewModelScope.launch {
            val entry = medications.getMedicationEntry(entryId)
            val canonicalEntryId = entry?.remoteId ?: entryId
            val logs = medications.getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, session.activeTargetUid)
            logs.forEach { log ->
                medications.deleteMedicationTakenLog(log)
                emitRemoteTakenDeletes(canonicalEntryId, log.date, log.id)
            }
            refreshTakenToday()
        }
    }

    suspend fun loadTakenLogsForEntryInRange(
        entryId:   Long,
        startDate: String,
        endDate:   String
    ): List<MedicationTakenLog> =
        try {
            medications.getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, session.activeTargetUid)
        } catch (_: Exception) { emptyList() }

    suspend fun loadTakenLogsForDate(date: String): List<MedicationTakenLog> =
        try {
            medications.getMedicationTakenLogsForDate(date, session.activeTargetUid)
        } catch (_: Exception) { emptyList() }

    suspend fun loadTakenLogsInRange(startDate: String, endDate: String): List<MedicationTakenLog> =
        try {
            medications.getMedicationTakenLogsInRange(startDate, endDate, session.activeTargetUid)
        } catch (_: Exception) { emptyList() }

    fun markRemoteEntryTakenToday(remoteEntryId: Long, takenByUid: String? = null, date: String = currentDay.value) {
        if (date == currentDay.value) updateCurrentDayIfNeeded()
        onMedicationTakenToggled?.invoke(MarkMedicationTakenUseCase.takenFact(remoteEntryId, date, takenByUid), null)
        if (date == currentDay.value) {
            _takenEntryIdsToday.value = _takenEntryIdsToday.value + remoteEntryId
        }
    }

    fun unmarkRemoteEntryTakenToday(remoteEntryId: Long, remoteLogId: Long, date: String = currentDay.value) {
        onMedicationTakenToggled?.invoke(null, remoteLogId)
        if (date == currentDay.value) {
            _takenEntryIdsToday.value = _takenEntryIdsToday.value - remoteEntryId
        }
    }

    private fun emitRemoteTakenDeletes(canonicalEntryId: Long, date: String, legacyId: Long) {
        val factId = medicationTakenFactId(canonicalEntryId, date)
        onMedicationTakenToggled?.invoke(null, factId)
        if (legacyId != factId) onMedicationTakenToggled?.invoke(null, legacyId)
    }

    private suspend fun refreshTakenToday() {
        updateCurrentDayIfNeeded()
        val logs = medications.getMedicationTakenLogsForDate(currentDay.value, session.activeTargetUid)
        _takenEntryIdsToday.value = logs.map { it.medicationEntryId }.toSet()
    }

    internal fun updateCurrentDayIfNeeded(): Boolean {
        val today = todayProvider()
        if (today == _currentDay.value) return false
        _takenEntryIdsToday.value = emptySet()
        _currentDay.value = today
        return true
    }

    private suspend fun refreshActiveMedicationEntries() {
        _activeMedicationEntries.value = try {
            if (session.activeTargetUid != null) {
                medications.getActiveMedicationEntriesTarget(session.activeTargetUid!!)
            } else {
                medications.getActiveMedicationEntriesOwn()
            }
        } catch (_: Exception) { emptyList() }
        refreshTakenToday()
    }

    private suspend fun refreshAllMedicationEntries() {
        _allMedicationEntries.value = try {
            if (session.activeTargetUid != null) {
                medications.getAllMedicationEntriesTarget(session.activeTargetUid!!)
            } else {
                medications.getAllMedicationEntriesOwn()
            }
        } catch (_: Exception) { emptyList() }
    }

    fun insertQuickMark(date: String, timeSlot: TimeSlot, hour: Int?, icon: String, stationId: Int) {
        viewModelScope.launch {
            val mark = QuickMark(id = newRecordId(), date = date, timeSlot = timeSlot, hour = hour, icon = icon, targetUid = session.activeTargetUid, stationId = stationId)
            val rowId = dayMarks.insertQuickMark(mark)
            onQuickMarkInserted?.invoke(mark.copy(id = rowId))
            loadCalendar()
            refreshSelectedDayQuickMarks(date)
        }
    }

    fun updateQuickMark(mark: QuickMark) {
        viewModelScope.launch {
            val rowsUpdated = dayMarks.updateQuickMark(mark)
            if (rowsUpdated == 0) {
                loadCalendar()
                refreshSelectedDayQuickMarks(mark.date)
                return@launch
            }
            onQuickMarkCorrected?.invoke(mark)
            loadCalendar()
            refreshSelectedDayQuickMarks(mark.date)
        }
    }

    fun deleteQuickMark(mark: QuickMark) {
        viewModelScope.launch {
            dayMarks.deleteQuickMark(mark)
            onQuickMarkDeleted?.invoke(mark.id)
            loadCalendar()
            refreshSelectedDayQuickMarks(mark.date)
        }
    }

    private fun primaryMonitoredSymptomId(): Long? = ToggleDayMarkUseCase.primaryMonitoredSymptomId(_monitoredSymptomIds.value)

    private val dayMarkWrites = ToggleDayMarkUseCase.Writes(
        currentStationId = ::currentStationId,
        onDiaryEntrySaved = { entry, symptoms, allergens -> onDiaryEntrySaved?.invoke(entry, symptoms, allergens) },
        onDiaryEntryDeleted = { id -> onDiaryEntryDeleted?.invoke(id) },
        onSymptomMarkToggled = { mark, deletedId -> onSymptomMarkToggled?.invoke(mark, deletedId) }
    )

    private suspend fun changeDayMark(change: ToggleDayMarkUseCase.Change, dateStr: String, note: String, targetUid: String?) {
        when (toggleDayMark(change, dateStr, note, targetUid, { _monitoredSymptomIds.value }, dayMarkWrites)) {
            ToggleDayMarkUseCase.Stored.DIARY_ENTRY -> refreshAfterDiarySymptomToggle()
            ToggleDayMarkUseCase.Stored.SYMPTOM_MARK -> refreshSymptomMarks()
        }
    }

    fun toggleSymptomMark(dateStr: String, note: String = "", targetUid: String? = null) {
        viewModelScope.launch {
            val effectiveTargetUid = targetUid ?: session.activeTargetUid
            dayLock(dateStr, effectiveTargetUid).withLock {
                changeDayMark(ToggleDayMarkUseCase.Change.Toggle, dateStr, note, effectiveTargetUid)
            }
        }
    }

    fun markDay(dateStr: String, note: String = "") {
        viewModelScope.launch {
            val targetUid = session.activeTargetUid
            dayLock(dateStr, targetUid).withLock {
                changeDayMark(ToggleDayMarkUseCase.Change.Mark, dateStr, note, targetUid)
            }
        }
    }

    fun removeSymptomMark(dateStr: String, markId: Long) {
        viewModelScope.launch {
            val targetUid = session.activeTargetUid
            dayLock(dateStr, targetUid).withLock {
                val existing = dayMarks.getSymptomMarkForDate(dateStr, targetUid)?.takeIf { it.id == markId }
                if (existing != null) {
                    dayMarks.deleteSymptomMark(existing)
                    onSymptomMarkToggled?.invoke(null, existing.id)
                }
                refreshSymptomMarks()
            }
        }
    }

    fun removeEntryDayMark(dateStr: String, entryId: Long) {
        viewModelScope.launch {
            val targetUid = session.activeTargetUid
            dayLock(dateStr, targetUid).withLock {
                changeDayMark(ToggleDayMarkUseCase.Change.RemoveFromEntry(entryId), dateStr, "", targetUid)
            }
        }
    }

    private suspend fun refreshAfterDiarySymptomToggle() {
        refreshSymptomMarks()
        loadCalendar()
    }

    fun updateSymptomMarkNote(
        dateStr: String,
        note: String,
        stationId: Int,
        ref: DayMarkRef? = null,
        onApplied: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val targetUid = session.activeTargetUid
            dayLock(dateStr, targetUid).withLock {
                val fromDiaryEntry = ref?.fromDiaryEntry ?: (primaryMonitoredSymptomId() != null)
                if (fromDiaryEntry) {
                    val entry = diaryEntries.getEntriesForDate(dateStr, targetUid)
                        .firstOrNull { ref == null || it.id == ref.id }
                    if (entry == null) {
                        onApplied(false)
                        return@withLock
                    }
                    val updated = entry.copy(notes = note, stationId = stationId)
                    diaryEntries.updateEntry(updated)
                    onDiaryEntrySaved?.invoke(updated, diaryEntries.getDiarySymptomsForEntry(entry.id), diaryEntries.getAllergensForEntryOnce(entry.id))
                } else {
                    val existing = dayMarks.getSymptomMarkForDate(dateStr, targetUid)
                        ?.takeIf { ref == null || it.id == ref.id }
                    if (existing == null) {
                        onApplied(false)
                        return@withLock
                    }
                    val updated = existing.copy(notes = note, stationId = stationId)
                    dayMarks.updateSymptomMark(updated)
                    onSymptomMarkToggled?.invoke(updated, null)
                }
                refreshSymptomMarks()
                onApplied(true)
            }
        }
    }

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

    private suspend fun refreshSelectedDayQuickMarks(date: String) {
        val current = _selectedDay.value ?: return
        if (current.dateStr != date) return
        val updatedMarks = dayMarks.getQuickMarksForDate(date, session.activeTargetUid)
        _selectedDay.value = current.copy(quickMarks = updatedMarks)
    }

    private suspend fun refreshSymptomMarks() {
        publishSymptomMarks(monthGrid.loadSymptomMarksForMonth(session.monthKey))
    }

    private fun publishSymptomMarks(result: CalendarMonthGrid.SymptomMarksResult) {
        _symptomMarkedDates.value  = result.dates
        _localSymptomMarks.value   = result.marks
        _localEntryMarkDates.value = result.entryDates
    }

    private fun loadCalendar() {
        viewModelScope.launch {
            _calendarState.value = CalendarUiState.Loading
            val cacheKey = session.monthKey

            val oieForMonth = monthGrid.loadOieForMonth(cacheKey)
            syncMedicationStatuses()

            val datesWithEntries = diaryEntries.getDatesWithEntries(cacheKey, session.activeTargetUid).toSet()
            val monthQuickMarks = dayMarks.getQuickMarksForMonth(cacheKey, session.activeTargetUid)
            _localQuickMarkIds.value = monthQuickMarks.map { it.id }.toSet()
            val quickMarksByDate = monthQuickMarks
                .groupBy { it.date }
                .mapValues { (_, marks) -> marks.map { it.icon } }
            val symptomMarks = monthGrid.loadSymptomMarksForMonth(cacheKey)
            val symptomIconsByDate = monthGrid.loadSymptomIconsByDate(cacheKey)
            val medicationData = monthGrid.loadMedicationDataForMonth(cacheKey)
            refreshMedicationLists()

            publishSymptomMarks(symptomMarks)

            val days = monthGrid.buildCalendarDays(
                oieForMonth,
                datesWithEntries,
                quickMarksByDate,
                symptomIconsByDate,
                medicationData.entries,
                medicationData.records
            )
            _calendarState.value = CalendarUiState.Ready(
                year       = session.currentYear,
                month      = session.currentMonth,
                monthLabel = DateUtils.formatMonthLabel(session.currentYear, session.currentMonth),
                days       = days
            )
        }
    }

    private suspend fun syncMedicationStatuses() {
        try {
            val newlyCompletedIds = medications.syncMedicationStatuses(currentDay.value)
            newlyCompletedIds.forEach { id ->
                val stored = try { medications.getMedicationEntry(id) } catch (_: Exception) { null }
                if (stored != null) {
                    reminderScheduler.cancelReminder(stored)
                } else {
                    reminderScheduler.cancelReminder(id, null)
                }
            }
        } catch (_: Exception) {}
    }

    private suspend fun refreshMedicationLists() {
        _activeMedicationEntries.value = try {
            if (session.activeTargetUid != null) medications.getActiveMedicationEntriesTarget(session.activeTargetUid!!) else medications.getActiveMedicationEntriesOwn()
        } catch (_: Exception) { emptyList() }

        _allMedicationEntries.value = try {
            if (session.activeTargetUid != null) medications.getAllMedicationEntriesTarget(session.activeTargetUid!!) else medications.getAllMedicationEntriesOwn()
        } catch (_: Exception) { emptyList() }
    }

    companion object {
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
