package ee.nano.ui.diary

import ee.nano.domain.model.DayRecordConstraints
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
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IPendingCleanupRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.ui.analysis.SyncedSymptomCatalogue

import android.database.sqlite.SQLiteConstraintException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.enum.OieIndicator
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
import java.time.LocalDate
import ee.nano.util.AppLog

class CalendarViewModel(
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val oieRepo: IOieRepository,
    private val reminderScheduler: IMedicationReminderScheduler,
    private val pendingCleanups: IPendingCleanupRepository,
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

    private val _activeTargetUidFlow = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val allMedications: StateFlow<List<MedicationRecord>> = _activeTargetUidFlow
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

    private var _activeTargetUid: String? = null
    private var _activeTargetName: String? = null

    fun setActiveTargetUid(uid: String?, name: String? = null) {
        if (_activeTargetUid != uid || _activeTargetName != name) {
            if (_activeTargetUid != uid) _selectedDay.value = null
            _activeTargetUid = uid
            _activeTargetName = name
            _activeTargetUidFlow.value = uid
            loadCalendar()
        }
    }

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

    private var currentYear:  Int
    private var currentMonth: Int

    private val oieCache = mutableMapOf<String, List<OieMeasurement>>()

    init {
        val now = LocalDate.now()
        currentYear  = now.year
        currentMonth = now.monthValue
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

    fun navigateMonth(delta: Int) {
        currentMonth += delta
        when {
            currentMonth > 12 -> { currentMonth = 1;  currentYear++ }
            currentMonth < 1  -> { currentMonth = 12; currentYear-- }
        }
        loadCalendar()
    }

    fun navigateToMonth(year: Int, month: Int) {
        currentYear  = year
        currentMonth = month.coerceIn(1, 12)
        loadCalendar()
    }

    fun selectDay(
        dateStr: String,
        remoteDiaryDetails: List<DiaryEntryWithDetails> = emptyList(),
        remoteQuickMarks: List<QuickMark> = emptyList(),
        remoteMedicationEntries: List<MedicationEntry> = emptyList(),
        remoteMedicationRecords: List<MedicationRecord> = emptyList()
    ) {
        viewModelScope.launch {
            val remoteDetail = remoteDiaryDetails.firstOrNull { it.entry.date == dateStr }
            val localEntry = diaryEntries.getEntriesForDate(dateStr, _activeTargetUid).firstOrNull()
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

            val cacheKey = dateStr.take(7)
            val oieForDay = (oieCache[cacheKey] ?: emptyList())
                .filter { it.measured.startsWith(dateStr) }

            val localQuickMarks = dayMarks.getQuickMarksForDate(dateStr, _activeTargetUid)
            val quickMarks = (localQuickMarks + remoteQuickMarks.filter { it.date == dateStr })
                .distinctBy { it.id }

            val localMedicationEntries =
                try { medications.getMedicationEntriesForDate(dateStr, _activeTargetUid) } catch (_: Exception) { emptyList() }
            val medicationEntries = (localMedicationEntries + remoteMedicationEntries)
                .filter { it.isActiveOnDate(dateStr) }
                .distinctBy { it.id }
            val medicationRecords =
                (try { medications.getAllMedicationsOnce(_activeTargetUid).associateBy { it.id } } catch (_: Exception) { emptyMap() }) +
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
        val medicationId = record
            ?.takeIf { medications.getMedicationRecord(it.id) == null }
            ?.let { medications.adoptMedicationRecord(it, _activeTargetUid) }
            ?: requested.medicationId
        val entry = requested.copy(medicationId = medicationId)
        val existing = medications.getMedicationEntryByMatch(entry.medicationId, entry.startDate, entry.targetUid)
        val entryWithId: MedicationEntry
        if (existing != null) {
            entryWithId = entry.copy(id = existing.id, remoteId = existing.remoteId)
            medications.updateMedicationEntry(entryWithId)
            if (existing.reminderEnabled) reminderScheduler.cancelReminder(existing)
            onMedicationEntryUpdated?.invoke(entryWithId)
        } else {
            val newEntry = if (entry.id == 0L) entry.copy(id = newRecordId()) else entry
            entryWithId = medications.insertMedicationEntryWithFreshId(newEntry)
            onMedicationEntryInserted?.invoke(entryWithId)
        }
        
        if (entryWithId.reminderEnabled) {
            val record = medications.getAllMedicationsOnce(_activeTargetUid).find { it.id == entryWithId.medicationId }
            val personName = _activeTargetName ?: profileStore.get().nickname
            reminderScheduler.scheduleReminder(
                entryWithId, record?.name ?: "", personName, isCustom = record?.isCustom == true
            )
        }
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
                val record = medications.getAllMedicationsOnce(_activeTargetUid).find { it.id == entry.medicationId }
                val personName = _activeTargetName ?: profileStore.get().nickname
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
            val tagged = medication.copy(targetUid = _activeTargetUid)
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
            val tagged = record.copy(targetUid = _activeTargetUid)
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
            val existing = medications.getMedicationTakenLogForDate(entryId, date, _activeTargetUid)
            if (existing == null) {
                val entry = medications.getMedicationEntry(entryId)
                val medicationEntryIdForUpload = entry?.remoteId ?: entryId
                val log = MedicationTakenLog(
                    medicationEntryId = medicationEntryIdForUpload,
                    date = date,
                    takenByUid = profileStore.get().firebaseUid
                )
                
                val roomLog = log.copy(medicationEntryId = entryId)
                medications.insertMedicationTakenLog(roomLog)
                
                val syncLog = log.copy(id = medicationTakenFactId(medicationEntryIdForUpload, date))
                onMedicationTakenToggled?.invoke(syncLog, null)

                if (entry != null && entry.startDate == entry.endDate) {
                    medications.updateMedicationStatus(entryId, MedicationStatus.COMPLETED)
                    loadCalendar()
                }
            }
            if (date == currentDay.value) refreshTakenToday()
        }
    }

    fun unmarkMedicationTaken(entryId: Long, date: String = currentDay.value) {
        viewModelScope.launch {
            if (date == currentDay.value) updateCurrentDayIfNeeded()
            val existing = medications.getMedicationTakenLogForDate(entryId, date, _activeTargetUid)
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
            val logs = medications.getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, _activeTargetUid)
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
            medications.getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, _activeTargetUid)
        } catch (_: Exception) { emptyList() }

    suspend fun loadTakenLogsForDate(date: String): List<MedicationTakenLog> =
        try {
            medications.getMedicationTakenLogsForDate(date, _activeTargetUid)
        } catch (_: Exception) { emptyList() }

    suspend fun loadTakenLogsInRange(startDate: String, endDate: String): List<MedicationTakenLog> =
        try {
            medications.getMedicationTakenLogsInRange(startDate, endDate, _activeTargetUid)
        } catch (_: Exception) { emptyList() }

    fun markRemoteEntryTakenToday(remoteEntryId: Long, takenByUid: String? = null, date: String = currentDay.value) {
        if (date == currentDay.value) updateCurrentDayIfNeeded()
        val log = MedicationTakenLog(
            id                = medicationTakenFactId(remoteEntryId, date),
            medicationEntryId = remoteEntryId,
            date              = date,
            takenByUid        = takenByUid
        )
        onMedicationTakenToggled?.invoke(log, null)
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
        val logs = medications.getMedicationTakenLogsForDate(currentDay.value, _activeTargetUid)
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
            if (_activeTargetUid != null) {
                medications.getActiveMedicationEntriesTarget(_activeTargetUid!!)
            } else {
                medications.getActiveMedicationEntriesOwn()
            }
        } catch (_: Exception) { emptyList() }
        refreshTakenToday()
    }

    private suspend fun refreshAllMedicationEntries() {
        _allMedicationEntries.value = try {
            if (_activeTargetUid != null) {
                medications.getAllMedicationEntriesTarget(_activeTargetUid!!)
            } else {
                medications.getAllMedicationEntriesOwn()
            }
        } catch (_: Exception) { emptyList() }
    }

    fun insertQuickMark(date: String, timeSlot: TimeSlot, hour: Int?, icon: String, stationId: Int) {
        viewModelScope.launch {
            val mark = QuickMark(id = newRecordId(), date = date, timeSlot = timeSlot, hour = hour, icon = icon, targetUid = _activeTargetUid, stationId = stationId)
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

    private fun primaryMonitoredSymptomId(): Long? = _monitoredSymptomIds.value.find { it > 0 }

    fun toggleSymptomMark(dateStr: String, note: String = "", targetUid: String? = null) {
        viewModelScope.launch {
            val effectiveTargetUid = targetUid ?: _activeTargetUid
            dayLock(dateStr, effectiveTargetUid).withLock {
                val primarySymptomId = primaryMonitoredSymptomId()
                if (primarySymptomId != null) {
                    toggleDiarySymptom(dateStr, note, effectiveTargetUid, primarySymptomId)
                    refreshAfterDiarySymptomToggle()
                } else {
                    toggleLocalSymptomMark(dateStr, note, effectiveTargetUid)
                    refreshSymptomMarks()
                }
            }
        }
    }

    fun markDay(dateStr: String, note: String = "") {
        viewModelScope.launch {
            val targetUid = _activeTargetUid
            dayLock(dateStr, targetUid).withLock {
                val primarySymptomId = primaryMonitoredSymptomId()
                if (primarySymptomId != null) {
                    val entry = diaryEntries.getEntriesForDate(dateStr, targetUid).firstOrNull()
                    if (entry == null) {
                        createDiaryEntryWithSymptom(dateStr, note, targetUid, primarySymptomId)
                    } else {
                        val withNote = if (note.isBlank()) entry else entry.copy(notes = DayRecordMerge.notes(listOf(entry.notes, note)))
                        if (withNote != entry) diaryEntries.updateEntry(withNote)
                        val symptoms = diaryEntries.getDiarySymptomsForEntry(entry.id)
                        if (symptoms.none { it.symptomId == primarySymptomId }) {
                            addDiarySymptom(withNote, symptoms, primarySymptomId)
                        } else if (withNote != entry) {
                            onDiaryEntrySaved?.invoke(withNote, symptoms, diaryEntries.getAllergensForEntryOnce(entry.id))
                        }
                    }
                    refreshAfterDiarySymptomToggle()
                } else {
                    val existing = dayMarks.getSymptomMarkForDate(dateStr, targetUid)
                    if (existing == null) {
                        insertLocalSymptomMark(dateStr, note, targetUid)
                    } else {
                        val withNote = if (note.isBlank()) existing else existing.copy(notes = DayRecordMerge.notes(listOf(existing.notes, note)))
                        if (withNote != existing) {
                            dayMarks.updateSymptomMark(withNote)
                            onSymptomMarkToggled?.invoke(withNote, null)
                        }
                    }
                    refreshSymptomMarks()
                }
            }
        }
    }

    fun removeSymptomMark(dateStr: String, markId: Long) {
        viewModelScope.launch {
            val targetUid = _activeTargetUid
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
            val targetUid = _activeTargetUid
            dayLock(dateStr, targetUid).withLock {
                val entry = diaryEntries.getEntriesForDate(dateStr, targetUid).firstOrNull { it.id == entryId }
                if (entry != null) {
                    val monitored = _monitoredSymptomIds.value.filter { it > 0 }.toSet()
                    var symptoms = diaryEntries.getDiarySymptomsForEntry(entry.id)
                    symptoms.filter { it.symptomId in monitored }.forEach { symptom ->
                        removeDiarySymptom(entry, symptoms, symptom.symptomId)
                        symptoms = symptoms - symptom
                    }
                }
                refreshAfterDiarySymptomToggle()
            }
        }
    }

    private suspend fun toggleDiarySymptom(dateStr: String, note: String, targetUid: String?, symptomId: Long) {
        val entry = diaryEntries.getEntriesForDate(dateStr, targetUid).firstOrNull()
        if (entry == null) {
            createDiaryEntryWithSymptom(dateStr, note, targetUid, symptomId)
            return
        }

        val symptoms = diaryEntries.getDiarySymptomsForEntry(entry.id)
        if (symptoms.any { it.symptomId == symptomId }) {
            removeDiarySymptom(entry, symptoms, symptomId)
        } else {
            addDiarySymptom(entry, symptoms, symptomId)
        }
    }

    private suspend fun createDiaryEntryWithSymptom(
        dateStr: String,
        note: String,
        targetUid: String?,
        symptomId: Long
    ) {
        val entry = DiaryEntry(
            id = newRecordId(),
            date = dateStr,
            notes = note,
            overallSeverity = ONE_TAP_ENTRY_OVERALL_SEVERITY,
            targetUid = targetUid,
            stationId = currentStationId()
        )
        val entryId = try {
            diaryEntries.insertEntry(entry)
        } catch (e: SQLiteConstraintException) {
            if (!isOneEntryPerDateViolation(e)) throw e
            val existing = diaryEntries.getEntriesForDate(dateStr, targetUid).firstOrNull() ?: throw e
            val symptoms = diaryEntries.getDiarySymptomsForEntry(existing.id)
            if (symptoms.none { it.symptomId == symptomId }) addDiarySymptom(existing, symptoms, symptomId)
            return
        }
        val symptom = DiarySymptom(entryId, symptomId, severity = null)
        diaryEntries.insertDiarySymptom(symptom)
        onDiaryEntrySaved?.invoke(entry.copy(id = entryId), listOf(symptom), emptyList())
    }

    private suspend fun removeDiarySymptom(entry: DiaryEntry, symptoms: List<DiarySymptom>, symptomId: Long) {
        diaryEntries.deleteDiarySymptom(entry.id, symptomId)
        val remainingSymptoms = symptoms.filterNot { it.symptomId == symptomId }
        val allergens = diaryEntries.getAllergensForEntryOnce(entry.id)
        if (remainingSymptoms.isEmpty() && allergens.isEmpty() && entry.notes.isBlank()) {
            diaryEntries.deleteEntry(entry)
            onDiaryEntryDeleted?.invoke(entry.id)
        } else {
            onDiaryEntrySaved?.invoke(entry, remainingSymptoms, allergens)
        }
    }

    private suspend fun addDiarySymptom(entry: DiaryEntry, symptoms: List<DiarySymptom>, symptomId: Long) {
        val symptom = DiarySymptom(entry.id, symptomId, severity = null)
        diaryEntries.insertDiarySymptom(symptom)
        onDiaryEntrySaved?.invoke(entry, symptoms + symptom, diaryEntries.getAllergensForEntryOnce(entry.id))
    }

    private suspend fun refreshAfterDiarySymptomToggle() {
        refreshSymptomMarks()
        loadCalendar()
    }

    private suspend fun toggleLocalSymptomMark(dateStr: String, note: String, targetUid: String?) {
        val existingMark = dayMarks.getSymptomMarkForDate(dateStr, targetUid)
        if (existingMark != null) {
            dayMarks.deleteSymptomMark(existingMark)
            onSymptomMarkToggled?.invoke(null, existingMark.id)
            return
        }
        insertLocalSymptomMark(dateStr, note, targetUid)
    }

    private suspend fun insertLocalSymptomMark(dateStr: String, note: String, targetUid: String?) {
        val mark = SymptomMark(id = newRecordId(), date = dateStr, notes = note, targetUid = targetUid, stationId = currentStationId())
        val id = try {
            dayMarks.insertSymptomMark(mark)
        } catch (e: SQLiteConstraintException) {
            if (e.message?.contains(DayRecordConstraints.ONE_SELF_MARK_PER_DATE) != true) throw e
            return
        }
        onSymptomMarkToggled?.invoke(mark.copy(id = id), null)
    }

    fun updateSymptomMarkNote(
        dateStr: String,
        note: String,
        stationId: Int,
        ref: DayMarkRef? = null,
        onApplied: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val targetUid = _activeTargetUid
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
            val targetUid = _activeTargetUid
            dayLock(dateStr, targetUid).withLock {
                val form = EntryForm(dateStr, existingEntry, timeSlot, hour, overallSeverity, notes,
                    resolveSyncedSymptoms(selectedSymptoms, syncedSymptomRecords), allergens, stationId, targetUid)
                try {
                    persistEntryForm(form, diaryEntries.getEntriesForDate(dateStr, targetUid).firstOrNull())
                } catch (e: SQLiteConstraintException) {
                    if (!isOneEntryPerDateViolation(e)) throw e
                    persistEntryForm(form, diaryEntries.getEntriesForDate(dateStr, targetUid).firstOrNull() ?: throw e)
                }
                _selectedDay.value = null
                loadCalendar()
            }
        }
    }

    private data class EntryForm(
        val dateStr: String,
        val existingEntry: DiaryEntry?,
        val timeSlot: TimeSlot,
        val hour: Int?,
        val overallSeverity: Int,
        val notes: String,
        val symptoms: Map<Long, Int?>,
        val allergens: List<AllergenEntry>,
        val stationId: Int,
        val targetUid: String?
    )

    private suspend fun persistEntryForm(form: EntryForm, local: DiaryEntry?) {
        val entryToSync: DiaryEntry
        val symptomRows: List<DiarySymptom>
        val allergenRows: List<AllergenEntry>
        var replacedRemoteId: Long? = null
        when {
            local != null && form.existingEntry?.id == local.id -> {
                entryToSync = local.copy(
                    timeSlot        = form.timeSlot,
                    hour            = form.hour,
                    overallSeverity = form.overallSeverity,
                    notes           = form.notes,
                    stationId       = form.stationId
                )
                symptomRows = form.symptoms.map { (sid, sev) -> DiarySymptom(local.id, sid, sev) }
                allergenRows = form.allergens.map { it.copy(diaryEntryId = local.id, id = 0) }
            }
            local != null -> {
                entryToSync = local.copy(
                    overallSeverity = maxOf(local.overallSeverity, form.overallSeverity),
                    notes           = DayRecordMerge.notes(listOf(local.notes, form.notes))
                )
                symptomRows = DayRecordMerge.symptoms(
                    diaryEntries.getDiarySymptomsForEntry(local.id) + form.symptoms.map { (sid, sev) -> DiarySymptom(local.id, sid, sev) },
                    local.id
                )
                allergenRows = DayRecordMerge.allergens(
                    diaryEntries.getAllergensForEntryOnce(local.id) + form.allergens.map { it.copy(diaryEntryId = local.id) },
                    local.id
                ).map { it.copy(id = 0) }
                replacedRemoteId = form.existingEntry?.id?.takeIf { it != 0L && it != local.id }
            }
            else -> {
                val newEntry = (form.existingEntry ?: DiaryEntry(id = newRecordId(), date = form.dateStr, stationId = form.stationId)).copy(
                    date            = form.dateStr,
                    timeSlot        = form.timeSlot,
                    hour            = form.hour,
                    overallSeverity = form.overallSeverity,
                    notes           = form.notes,
                    targetUid       = form.targetUid,
                    stationId       = form.stationId
                )
                val entryId = diaryEntries.insertEntry(newEntry)
                entryToSync = newEntry.copy(id = entryId)
                symptomRows = form.symptoms.map { (sid, sev) -> DiarySymptom(entryId, sid, sev) }
                allergenRows = form.allergens.map { it.copy(diaryEntryId = entryId, id = 0) }
            }
        }
        if (local != null) {
            diaryEntries.updateEntry(entryToSync)
            diaryEntries.deleteDiarySymptomsByEntry(local.id)
            diaryEntries.deleteAllergensByEntry(local.id)
        }
        symptomRows.forEach { diaryEntries.insertDiarySymptom(it) }
        allergenRows.forEach { diaryEntries.insertAllergen(it) }
        onDiaryEntrySaved?.invoke(entryToSync, symptomRows, allergenRows)
        replacedRemoteId?.let { loser ->
            pendingCleanups.insertPendingRemoteCleanup(
                PendingRemoteCleanup(kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = loser, survivorId = entryToSync.id, targetUid = form.targetUid)
            )
            onPendingRemoteCleanup?.invoke()
        }
    }

    private fun isOneEntryPerDateViolation(e: SQLiteConstraintException): Boolean {
        val message = e.message.orEmpty()
        return DayRecordConstraints.ONE_SELF_ENTRY_PER_DATE in message || "UNIQUE constraint failed: diary_entries" in message
    }

    private val createdSymptomRecords = mutableMapOf<Long, SymptomRecord>()

    fun symptomRecordsFor(ids: Set<Long>): List<SymptomRecord> =
        (allSymptoms.value + createdSymptomRecords.values).filter { it.id in ids }.distinctBy { it.id }

    private suspend fun resolveSyncedSymptoms(
        selected: Map<Long, Int?>,
        syncedRecords: List<SymptomRecord>
    ): Map<Long, Int?> {
        if (selected.keys.none { it < 0 }) return selected
        val local = symptomCatalog.getAllSymptomsOnce()
        val resolved = LinkedHashMap<Long, Int?>()
        selected.forEach { (id, severity) ->
            val localId = if (id >= 0) id else {
                val record = syncedRecords.find { it.id == id } ?: return@forEach
                val name = record.nameEt.trim()
                local.find { it.nameEt.trim() == name && it.isCustom == record.isCustom }?.id
                    ?: local.find { it.nameEt.trim() == name }?.id
                    ?: SymptomRecord(nameEt = name, icon = record.icon, isCustom = true).let { created ->
                        symptomCatalog.insertSymptom(created).also { createdSymptomRecords[it] = created.copy(id = it) }
                    }
            }
            resolved[localId] = DayRecordMerge.severity(resolved[localId], severity)
        }
        return resolved
    }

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
        val updatedMarks = dayMarks.getQuickMarksForDate(date, _activeTargetUid)
        _selectedDay.value = current.copy(quickMarks = updatedMarks)
    }

    private suspend fun refreshSymptomMarks() {
        val cacheKey = "$currentYear-${currentMonth.toString().padStart(2, '0')}"
        publishSymptomMarks(loadSymptomMarksForMonth(cacheKey))
    }

    private fun publishSymptomMarks(result: SymptomMarksResult) {
        _symptomMarkedDates.value  = result.dates
        _localSymptomMarks.value   = result.marks
        _localEntryMarkDates.value = result.entryDates
    }

    private fun loadCalendar() {
        viewModelScope.launch {
            _calendarState.value = CalendarUiState.Loading
            val cacheKey = "$currentYear-${currentMonth.toString().padStart(2, '0')}"

            val oieForMonth = loadOieForMonth(cacheKey)
            syncMedicationStatuses()

            val datesWithEntries = diaryEntries.getDatesWithEntries(cacheKey, _activeTargetUid).toSet()
            val monthQuickMarks = dayMarks.getQuickMarksForMonth(cacheKey, _activeTargetUid)
            _localQuickMarkIds.value = monthQuickMarks.map { it.id }.toSet()
            val quickMarksByDate = monthQuickMarks
                .groupBy { it.date }
                .mapValues { (_, marks) -> marks.map { it.icon } }
            val symptomMarks = loadSymptomMarksForMonth(cacheKey)
            val symptomIconsByDate = loadSymptomIconsByDate(cacheKey)
            val medicationData = loadMedicationDataForMonth(cacheKey)

            publishSymptomMarks(symptomMarks)

            val days = buildCalendarDays(
                oieForMonth,
                datesWithEntries,
                quickMarksByDate,
                symptomIconsByDate,
                medicationData.entries,
                medicationData.records
            )
            _calendarState.value = CalendarUiState.Ready(
                year       = currentYear,
                month      = currentMonth,
                monthLabel = DateUtils.formatMonthLabel(currentYear, currentMonth),
                days       = days
            )
        }
    }

    private suspend fun loadOieForMonth(cacheKey: String): List<OieMeasurement> {
        if (!oieCache.containsKey(cacheKey)) {
            oieCache[cacheKey] = try {
                oieRepo.getOieDataForMonth(currentYear, currentMonth)
            } catch (_: Exception) { emptyList() }
        }
        return oieCache[cacheKey] ?: emptyList()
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

    private data class SymptomMarksResult(
        val dates: Set<String>,
        val marks: List<SymptomMark>,
        val entryDates: Set<String> = emptySet()
    )

    private suspend fun loadSymptomMarksForMonth(cacheKey: String): SymptomMarksResult {
        val monthStart = "$cacheKey-01"
        val monthEnd   = "$cacheKey-31"
        val symptomIds = _monitoredSymptomIds.value
        return if (symptomIds.isNotEmpty()) {
            val specificIds = symptomIds.filter { it > 0 }
            val plainMarks = if (-1L in symptomIds) {
                try { dayMarks.getSymptomMarksInRange(monthStart, monthEnd, _activeTargetUid) } catch (_: Exception) { emptyList() }
            } else emptyList()

            val deEntries = if (specificIds.isNotEmpty()) {
                try { diaryEntries.getEntriesWithSymptomsInRange(specificIds, monthStart, monthEnd, _activeTargetUid) } catch (_: Exception) { emptyList() }
            } else emptyList()

            val entryMarks = deEntries.map { entry ->
                SymptomMark(id = entry.id, date = entry.date, notes = entry.notes, createdAt = entry.createdAt, targetUid = entry.targetUid, stationId = entry.stationId)
            }
            val entryDates = entryMarks.map { it.date }.toSet()
            SymptomMarksResult(
                dates = plainMarks.map { it.date }.toSet() + entryDates,
                marks = entryMarks + plainMarks.filter { it.date !in entryDates },
                entryDates = entryDates
            )
        } else {
            val rawSymptomMarks = try { dayMarks.getSymptomMarksInRange(monthStart, monthEnd, _activeTargetUid) } catch (_: Exception) { emptyList() }
            SymptomMarksResult(dates = rawSymptomMarks.map { it.date }.toSet(), marks = rawSymptomMarks)
        }
    }

    private suspend fun loadSymptomIconsByDate(cacheKey: String): Map<String, List<String>> {
        val monthStart = "$cacheKey-01"
        val monthEnd   = "$cacheKey-31"
        return try {
            val entriesById = diaryEntries.getEntriesInRange(monthStart, monthEnd, _activeTargetUid).associateBy { it.id }
            val symptomsById = symptomCatalog.getAllSymptomsOnce().associateBy { it.id }
            diaryEntries.getDiarySymptomsInRange(monthStart, monthEnd, _activeTargetUid)
                .mapNotNull { symptom ->
                    val date = entriesById[symptom.diaryEntryId]?.date ?: return@mapNotNull null
                    val icon = symptomsById[symptom.symptomId]?.icon ?: return@mapNotNull null
                    date to icon
                }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, icons) -> icons.distinct() }
        } catch (_: Exception) { emptyMap() }
    }

    private data class MedicationDataResult(val entries: List<MedicationEntry>, val records: Map<Long, MedicationRecord>)

    private suspend fun loadMedicationDataForMonth(cacheKey: String): MedicationDataResult {
        val monthStart = "$cacheKey-01"
        val monthEnd   = "$cacheKey-31"
        
        val entries = try {
            val local = if (_activeTargetUid != null) {
                medications.getMedicationEntriesForMonthTarget(monthStart, monthEnd, _activeTargetUid!!)
            } else {
                medications.getMedicationEntriesForMonthOwn(monthStart, monthEnd)
            }
            val external = _externalMedicationEntries.value.filter { entry ->
                entry.startDate <= monthEnd && (entry.endDate == null || entry.endDate >= monthStart)
            }
            (local + external).distinctBy { it.id }
        } catch (_: Exception) { emptyList() }

        val records = try {
            val local = medications.getAllMedicationsOnce(_activeTargetUid).associateBy { it.id }
            val external = _externalMedicationRecords.value.associateBy { it.id }
            local + external
        } catch (_: Exception) { emptyMap() }

        refreshMedicationLists()
        
        return MedicationDataResult(entries, records)
    }

    private suspend fun refreshMedicationLists() {
        _activeMedicationEntries.value = try {
            if (_activeTargetUid != null) medications.getActiveMedicationEntriesTarget(_activeTargetUid!!) else medications.getActiveMedicationEntriesOwn()
        } catch (_: Exception) { emptyList() }

        _allMedicationEntries.value = try {
            if (_activeTargetUid != null) medications.getAllMedicationEntriesTarget(_activeTargetUid!!) else medications.getAllMedicationEntriesOwn()
        } catch (_: Exception) { emptyList() }
    }

    companion object {
        private val dayLocks = mutableMapOf<String, Mutex>()

        private fun dayLock(date: String, targetUid: String?): Mutex =
            synchronized(dayLocks) { dayLocks.getOrPut("${targetUid.orEmpty()}|$date") { Mutex() } }

        private const val ONE_TAP_ENTRY_OVERALL_SEVERITY = 7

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

    private fun buildCalendarDays(
        oieData:         List<OieMeasurement>,
        datesWithEntries:   Set<String>,
        quickMarksByDate:   Map<String, List<String>> = emptyMap(),
        symptomIconsByDate:  Map<String, List<String>> = emptyMap(),
        medicationEntries:  List<MedicationEntry>     = emptyList(),
        medicationRecords:  Map<Long, MedicationRecord> = emptyMap()
    ): List<CalendarDay> {
        val todayStr = LocalDate.now().toString()

        val firstOfMonth = LocalDate.of(currentYear, currentMonth, 1)
        val firstDow = firstOfMonth.dayOfWeek.value
        val startOffset = (firstDow - 1) % 7
        val daysInMonth = firstOfMonth.lengthOfMonth()

        val oieByDate = oieData
            .groupBy { it.measured.take(10) }
            .mapValues { (_, readings) ->
                val dominantReading = readings.maxByOrNull { it.value.toFloatOrNull() ?: 0f }
                val maxVal = dominantReading?.value?.toFloatOrNull() ?: 0f
                val ind = dominantReading?.let { OieIndicator.fromId(it.indicator) }
                OieSeverity.fromMeasured(maxVal.toString(), ind)
            }

        val cells = mutableListOf<CalendarDay>()

        repeat(startOffset) { cells += CalendarDay(isPadding = true) }

        for (day in 1..daysInMonth) {
            val dateStr = "$currentYear-" +
                          "${currentMonth.toString().padStart(2,'0')}-" +
                          "${day.toString().padStart(2,'0')}"

            val activeMeds = medicationEntries
                .filter { it.isActiveOnDate(dateStr) }
                .mapNotNull { entry ->
                    val record = medicationRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationDayInfo(
                        entryId  = entry.id,
                        category = record.category,
                        status   = entry.status,
                        name     = record.name,
                        isCustom = record.isCustom
                    )
                }

            cells += CalendarDay(
                dateStr            = dateStr,
                dayNum             = day,
                oieMaxSeverity  = oieByDate[dateStr] ?: OieSeverity.NONE,
                hasDiaryEntry      = dateStr in datesWithEntries,
                isToday            = dateStr == todayStr,
                quickMarkIcons     = quickMarksByDate[dateStr] ?: emptyList(),
                symptomIcons       = symptomIconsByDate[dateStr] ?: emptyList(),
                activeMedications  = activeMeds
            )
        }

        val trailing = (7 - cells.size % 7) % 7
        repeat(trailing) { cells += CalendarDay(isPadding = true) }

        return cells
    }

}
