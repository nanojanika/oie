package ee.nano.ui.diary

import ee.nano.util.DateUtils
import ee.nano.data.local.DiaryDao
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.remote.DiaryEntryWithDetails
import ee.nano.data.remote.OieRepository
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.newRecordId
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.TimeSlot
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.notification.MedicationReminderScheduler

import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.enum.OieIndicator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class CalendarViewModel(
    private val dao:        DiaryDao,
    private val oieRepo: OieRepository,
    private val application: Application,
    private val todayProvider: () -> String = DateUtils::today,
    private val dayCheckIntervalMillis: Long = 60_000L,
    private val profileStore: IUserProfileRepository = UserProfileStore(application)
) : ViewModel() {

    private fun currentStationId(): Int = profileStore.getSelectedStation().id

    private val _calendarState = MutableStateFlow<CalendarUiState>(CalendarUiState.Loading)
    val calendarState: StateFlow<CalendarUiState> = _calendarState

    private val _selectedDay = MutableStateFlow<DiaryInitialData?>(null)
    val selectedDay: StateFlow<DiaryInitialData?> = _selectedDay

    val allSymptoms: StateFlow<List<SymptomRecord>> = dao.getAllSymptoms()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val allCustomIcons: StateFlow<List<CustomIcon>> = dao.getAllCustomIcons()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _activeTargetUidFlow = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val allMedications: StateFlow<List<MedicationRecord>> = _activeTargetUidFlow
        .flatMapLatest { uid -> dao.getAllMedications(uid) }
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

    private var _activeTargetUid: String? = null
    private var _activeTargetName: String? = null

    fun setActiveTargetUid(uid: String?, name: String? = null) {
        if (_activeTargetUid != uid || _activeTargetName != name) {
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

    private var _isGuestMode: Boolean = false

    fun setGuestMode(enabled: Boolean) {
        if (_isGuestMode == enabled) return
        _isGuestMode = enabled
        loadCalendar()
    }

    private val _localQuickMarkIds = MutableStateFlow<Set<Long>>(emptySet())
    val localQuickMarkIds: StateFlow<Set<Long>> = _localQuickMarkIds

    private val _symptomMarkedDates = MutableStateFlow<Set<String>>(emptySet())
    val symptomMarkedDates: StateFlow<Set<String>> = _symptomMarkedDates

    private val _localSymptomMarks = MutableStateFlow<List<SymptomMark>>(emptyList())
    val localSymptomMarks: StateFlow<List<SymptomMark>> = _localSymptomMarks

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
            val localEntry = if (isRemoteOnlyMode()) null else dao.getEntriesForDate(dateStr, _activeTargetUid).firstOrNull()
            val existingEntry = localEntry ?: remoteDetail?.entry

            val selectedSymptoms: Map<Long, Int> = when {
                remoteDetail != null && (isRemoteOnlyMode() || localEntry == null || localEntry.id == remoteDetail.entry.id) ->
                    remoteDetail.symptoms.associate { it.symptomId to it.severity }
                localEntry != null ->
                    dao.getDiarySymptomsForEntry(localEntry.id).associate { it.symptomId to it.severity }
                else -> emptyMap()
            }

            val allergens = when {
                remoteDetail != null && (isRemoteOnlyMode() || localEntry == null || localEntry.id == remoteDetail.entry.id) ->
                    remoteDetail.allergens
                localEntry != null ->
                    dao.getAllergensForEntryOnce(localEntry.id)
                else -> emptyList()
            }

            val cacheKey = dateStr.take(7)
            val oieForDay = (oieCache[cacheKey] ?: emptyList())
                .filter { it.measured.startsWith(dateStr) }

            val localQuickMarks = if (isRemoteOnlyMode()) emptyList() else dao.getQuickMarksForDate(dateStr, _activeTargetUid)
            val quickMarks = (localQuickMarks + remoteQuickMarks.filter { it.date == dateStr })
                .distinctBy { it.id }

            val localMedicationEntries = if (isRemoteOnlyMode()) {
                emptyList()
            } else {
                try { dao.getMedicationEntriesForDate(dateStr, _activeTargetUid) } catch (_: Exception) { emptyList() }
            }
            val medicationEntries = (localMedicationEntries + remoteMedicationEntries)
                .filter { it.isActiveOnDate(dateStr) }
                .distinctBy { it.id }
            val medicationRecords = if (isRemoteOnlyMode()) {
                remoteMedicationRecords.associateBy { it.id }
            } else {
                (try { dao.getAllMedicationsOnce(_activeTargetUid).associateBy { it.id } } catch (_: Exception) { emptyMap() }) +
                    remoteMedicationRecords.associateBy { it.id }
            }
            val activeMedications = medicationEntries.mapNotNull { entry ->
                val record = medicationRecords[entry.medicationId] ?: return@mapNotNull null
                MedicationDayInfo(
                    entryId  = entry.id,
                    category = record.category,
                    status   = entry.status,
                    name     = record.name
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
                stationId              = existingEntry?.stationId ?: currentStationId()
            )
        }
    }

    fun dismissDay() {
        _selectedDay.value = null
    }

    fun addCustomSymptom(nameEt: String, icon: String) {
        viewModelScope.launch {
            dao.insertSymptom(SymptomRecord(nameEt = nameEt, icon = icon, isCustom = true))
        }
    }

    fun addCustomIcon(icon: String) {
        viewModelScope.launch {
            dao.insertCustomIcon(CustomIcon(icon = icon))
        }
    }

    fun insertMedicationEntry(entry: MedicationEntry) {
        viewModelScope.launch {
            if (isRemoteOnlyMode()) {
                val remoteEntry = if (entry.id == 0L) entry.copy(id = newRemoteId()) else entry
                onMedicationEntryInserted?.invoke(remoteEntry)
                loadCalendar()
                return@launch
            }
            val existing = dao.getMedicationEntryByMatch(entry.medicationId, entry.startDate, entry.targetUid)
            val entryWithId: MedicationEntry
            if (existing != null) {
                entryWithId = entry.copy(id = existing.id)
                dao.updateMedicationEntry(entryWithId)
                onMedicationEntryUpdated?.invoke(entryWithId)
            } else {
                val newEntry = if (entry.id == 0L) entry.copy(id = newRecordId()) else entry
                val insertedId = dao.insertMedicationEntry(newEntry)
                entryWithId = newEntry.copy(id = insertedId)
                onMedicationEntryInserted?.invoke(entryWithId)
            }
            
            if (entryWithId.reminderEnabled) {
                val name = dao.getAllMedicationsOnce(_activeTargetUid).find { it.id == entryWithId.medicationId }?.name ?: ""
                val personName = _activeTargetName ?: profileStore.get().nickname
                MedicationReminderScheduler.scheduleReminder(application, entryWithId, name, personName)
            }
            loadCalendar()
            refreshActiveMedicationEntries()
            refreshAllMedicationEntries()
        }
    }

    fun updateMedicationEntry(entry: MedicationEntry) {
        viewModelScope.launch {
            if (isRemoteOnlyMode()) {
                onMedicationEntryUpdated?.invoke(entry)
                loadCalendar()
                return@launch
            }
            val oldTargetUid = dao.getMedicationEntry(entry.id)?.targetUid
            MedicationReminderScheduler.cancelReminder(application, entry.id, oldTargetUid)
            dao.updateMedicationEntry(entry)
            if (entry.reminderEnabled) {
                val name = dao.getAllMedicationsOnce(_activeTargetUid).find { it.id == entry.medicationId }?.name ?: ""
                val personName = _activeTargetName ?: profileStore.get().nickname
                MedicationReminderScheduler.scheduleReminder(application, entry, name, personName)
            }
            onMedicationEntryUpdated?.invoke(entry)
            loadCalendar()
            refreshActiveMedicationEntries()
            refreshAllMedicationEntries()
        }
    }

    fun deleteMedicationEntry(entry: MedicationEntry) {
        viewModelScope.launch {
            if (isRemoteOnlyMode()) {
                onMedicationEntryDeleted?.invoke(entry.id, entry.targetUid)
                loadCalendar()
                refreshActiveMedicationEntries()
                refreshAllMedicationEntries()
                return@launch
            }
            dao.deleteMedicationEntry(entry)
            MedicationReminderScheduler.cancelReminder(application, entry.id, entry.targetUid)
            onMedicationEntryDeleted?.invoke(entry.id, entry.targetUid)
            loadCalendar()
            refreshActiveMedicationEntries()
            refreshAllMedicationEntries()
        }
    }

    fun deleteMedicationEntryLocal(id: Long) {
        viewModelScope.launch {
            val targetUid = dao.getMedicationEntry(id)?.targetUid
            dao.deleteMedicationEntryById(id)
            MedicationReminderScheduler.cancelReminder(application, id, targetUid)
            loadCalendar()
            refreshActiveMedicationEntries()
            refreshAllMedicationEntries()
        }
    }

    fun insertMedicationRecord(medication: MedicationRecord) {
        viewModelScope.launch {
            val tagged = medication.copy(targetUid = _activeTargetUid)
            if (isRemoteOnlyMode()) {
                val remoteRecord = if (tagged.id == 0L) tagged.copy(id = newRemoteId()) else tagged
                onMedicationRecordInserted?.invoke(remoteRecord)
                return@launch
            }
            val existing = dao.getMedicationByName(tagged.name, tagged.targetUid)
            if (existing != null) {
                val updated = tagged.copy(id = existing.id)
                dao.updateMedication(updated)
                onMedicationRecordInserted?.invoke(updated)
            } else {
                val newRecord = if (tagged.id == 0L) tagged.copy(id = newRecordId()) else tagged
                val insertedId = dao.insertMedication(newRecord)
                onMedicationRecordInserted?.invoke(newRecord.copy(id = insertedId))
            }
        }
    }

    fun updateMedicationRecord(record: MedicationRecord) {
        viewModelScope.launch {
            val tagged = record.copy(targetUid = _activeTargetUid)
            if (isRemoteOnlyMode()) {
                onMedicationRecordUpdated?.invoke(tagged)
                return@launch
            }
            dao.updateMedication(tagged)
            onMedicationRecordUpdated?.invoke(tagged)
        }
    }

    fun deleteMedicationRecord(record: MedicationRecord) {
        viewModelScope.launch {
            if (isRemoteOnlyMode()) {
                onMedicationRecordDeleted?.invoke(record.id)
                loadCalendar()
                refreshActiveMedicationEntries()
                refreshAllMedicationEntries()
                return@launch
            }
            val entries = try { dao.getActiveMedicationEntries() } catch (_: Exception) { emptyList() }
            entries.filter { it.medicationId == record.id }.forEach { entry ->
                MedicationReminderScheduler.cancelReminder(application, entry.id, entry.targetUid)
            }
            dao.deleteMedication(record)
            onMedicationRecordDeleted?.invoke(record.id)
            loadCalendar()
            refreshActiveMedicationEntries()
            refreshAllMedicationEntries()
        }
    }

    fun updateSymptomRecord(record: SymptomRecord) {
        viewModelScope.launch {
            dao.updateSymptom(record)
        }
    }

    fun deleteSymptomRecord(record: SymptomRecord) {
        viewModelScope.launch {
            dao.deleteSymptomWithJunctions(record)
        }
    }

    fun markMedicationTaken(entryId: Long, date: String = currentDay.value) {
        viewModelScope.launch {
            if (date == currentDay.value) updateCurrentDayIfNeeded()
            val existing = dao.getMedicationTakenLogForDate(entryId, date, _activeTargetUid)
            if (existing == null) {
                val entry = dao.getMedicationEntry(entryId)
                val medicationEntryIdForUpload = entry?.remoteId ?: entryId
                val log = MedicationTakenLog(
                    medicationEntryId = medicationEntryIdForUpload,
                    date = date,
                    takenByUid = profileStore.get().firebaseUid
                )
                
                val roomLog = log.copy(medicationEntryId = entryId)
                dao.insertMedicationTakenLog(roomLog)
                
                val syncLog = log.copy(id = medicationTakenFactId(medicationEntryIdForUpload, date))
                onMedicationTakenToggled?.invoke(syncLog, null)

                if (entry != null && entry.startDate == entry.endDate) {
                    dao.updateMedicationStatus(entryId, MedicationStatus.COMPLETED)
                    loadCalendar()
                }
            }
            if (date == currentDay.value) refreshTakenToday()
        }
    }

    fun unmarkMedicationTaken(entryId: Long, date: String = currentDay.value) {
        viewModelScope.launch {
            if (date == currentDay.value) updateCurrentDayIfNeeded()
            val existing = dao.getMedicationTakenLogForDate(entryId, date, _activeTargetUid)
            if (existing != null) {
                dao.deleteMedicationTakenLog(existing)
                val entry = dao.getMedicationEntry(entryId)
                emitRemoteTakenDeletes(entry?.remoteId ?: entryId, date, existing.id)
            }
            if (date == currentDay.value) refreshTakenToday()
        }
    }

    fun deleteAllTakenLogsInRange(entryId: Long, startDate: String, endDate: String) {
        viewModelScope.launch {
            val entry = dao.getMedicationEntry(entryId)
            val canonicalEntryId = entry?.remoteId ?: entryId
            val logs = dao.getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, _activeTargetUid)
            logs.forEach { log ->
                dao.deleteMedicationTakenLog(log)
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
            dao.getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, _activeTargetUid)
        } catch (_: Exception) { emptyList() }

    suspend fun loadTakenLogsForDate(date: String): List<MedicationTakenLog> =
        try {
            dao.getMedicationTakenLogsForDate(date, _activeTargetUid)
        } catch (_: Exception) { emptyList() }

    suspend fun loadTakenLogsInRange(startDate: String, endDate: String): List<MedicationTakenLog> =
        try {
            dao.getMedicationTakenLogsInRange(startDate, endDate, _activeTargetUid)
        } catch (_: Exception) { emptyList() }

    fun adoptRemoteMedicationEntry(entry: MedicationEntry) {
        viewModelScope.launch {
            try {
                val existing = dao.getMedicationEntryByMatch(entry.medicationId, entry.startDate, entry.targetUid)
                if (existing != null) {
                    val updated = entry.copy(id = existing.id)
                    dao.updateMedicationEntry(updated)
                    loadCalendar()
                    refreshActiveMedicationEntries()
                    refreshAllMedicationEntries()
                    return@launch
                }
                val insertedId = dao.insertMedicationEntry(entry.copy(id = 0, remoteId = entry.id))
                val localEntry = entry.copy(id = insertedId, remoteId = entry.id)
                if (localEntry.reminderEnabled && localEntry.status == MedicationStatus.ACTIVE) {
                    val name = dao.getAllMedicationsOnce(_activeTargetUid).find { it.id == localEntry.medicationId }?.name ?: ""
                    if (name.isNotEmpty()) {
                        val personName = _activeTargetName ?: profileStore.get().nickname
                        MedicationReminderScheduler.scheduleReminder(application, localEntry, name, personName)
                    }
                }
                loadCalendar()
                refreshActiveMedicationEntries()
                refreshAllMedicationEntries()
            } catch (e: Exception) {
                android.util.Log.w("CalendarViewModel", "adoptRemoteMedicationEntry failed: ${e.message}")
            }
        }
    }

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
        val logs = dao.getMedicationTakenLogsForDate(currentDay.value, _activeTargetUid)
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
        if (isRemoteOnlyMode()) {
            _activeMedicationEntries.value = emptyList()
            _takenEntryIdsToday.value = emptySet()
            return
        }
        _activeMedicationEntries.value = try {
            if (_activeTargetUid != null) {
                dao.getActiveMedicationEntriesTarget(_activeTargetUid!!)
            } else {
                dao.getActiveMedicationEntriesOwn()
            }
        } catch (_: Exception) { emptyList() }
        refreshTakenToday()
    }

    private suspend fun refreshAllMedicationEntries() {
        if (isRemoteOnlyMode()) {
            _allMedicationEntries.value = emptyList()
            return
        }
        _allMedicationEntries.value = try {
            if (_activeTargetUid != null) {
                dao.getAllMedicationEntriesTarget(_activeTargetUid!!)
            } else {
                dao.getAllMedicationEntriesOwn()
            }
        } catch (_: Exception) { emptyList() }
    }

    fun insertQuickMark(date: String, timeSlot: TimeSlot, hour: Int?, icon: String, stationId: Int) {
        viewModelScope.launch {
            if (isRemoteOnlyMode()) {
                val mark = QuickMark(id = newRemoteId(), date = date, timeSlot = timeSlot, hour = hour, icon = icon, targetUid = _activeTargetUid, stationId = stationId)
                onQuickMarkInserted?.invoke(mark)
                addSelectedDayQuickMark(mark)
                loadCalendar()
                return@launch
            }
            val mark = QuickMark(id = newRecordId(), date = date, timeSlot = timeSlot, hour = hour, icon = icon, targetUid = _activeTargetUid, stationId = stationId)
            val rowId = dao.insertQuickMark(mark)
            onQuickMarkInserted?.invoke(mark.copy(id = rowId))
            loadCalendar()
            refreshSelectedDayQuickMarks(date)
        }
    }

    fun updateQuickMark(mark: QuickMark) {
        viewModelScope.launch {
            if (isRemoteOnlyMode()) {
                onQuickMarkCorrected?.invoke(mark)
                replaceSelectedDayQuickMark(mark)
                loadCalendar()
                return@launch
            }
            val rowsUpdated = dao.updateQuickMark(mark)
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
            if (isRemoteOnlyMode()) {
                onQuickMarkDeleted?.invoke(mark.id)
                removeSelectedDayQuickMark(mark)
                loadCalendar()
                return@launch
            }
            dao.deleteQuickMark(mark)
            onQuickMarkDeleted?.invoke(mark.id)
            loadCalendar()
            refreshSelectedDayQuickMarks(mark.date)
        }
    }

    fun toggleSymptomMark(dateStr: String, note: String = "", targetUid: String? = null) {
        viewModelScope.launch {
            val effectiveTargetUid = targetUid ?: _activeTargetUid
            val primarySymptomId = _monitoredSymptomIds.value.find { it > 0 }
            if (primarySymptomId != null) {
                if (isRemoteOnlyMode()) return@launch
                toggleDiarySymptom(dateStr, note, effectiveTargetUid, primarySymptomId)
                refreshAfterDiarySymptomToggle()
                return@launch
            }

            if (isRemoteOnlyMode()) {
                emitRemoteSymptomMark(dateStr, note, effectiveTargetUid)
                return@launch
            }
            toggleLocalSymptomMark(dateStr, note, effectiveTargetUid)
            refreshSymptomMarks()
        }
    }

    private suspend fun toggleDiarySymptom(dateStr: String, note: String, targetUid: String?, symptomId: Long) {
        val entry = dao.getEntriesForDate(dateStr, targetUid).firstOrNull()
        if (entry == null) {
            createDiaryEntryWithSymptom(dateStr, note, targetUid, symptomId)
            return
        }

        val symptoms = dao.getDiarySymptomsForEntry(entry.id)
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
            overallSeverity = SYMPTOM_MARK_SEVERITY,
            targetUid = targetUid,
            stationId = currentStationId()
        )
        val entryId = dao.insertEntry(entry)
        val symptom = DiarySymptom(entryId, symptomId, SYMPTOM_MARK_SEVERITY)
        dao.insertDiarySymptom(symptom)
        onDiaryEntrySaved?.invoke(entry.copy(id = entryId), listOf(symptom), emptyList())
    }

    private suspend fun removeDiarySymptom(entry: DiaryEntry, symptoms: List<DiarySymptom>, symptomId: Long) {
        dao.deleteDiarySymptom(entry.id, symptomId)
        val remainingSymptoms = symptoms.filterNot { it.symptomId == symptomId }
        val allergens = dao.getAllergensForEntryOnce(entry.id)
        if (remainingSymptoms.isEmpty() && allergens.isEmpty() && entry.notes.isBlank()) {
            dao.deleteEntry(entry)
            onDiaryEntryDeleted?.invoke(entry.id)
        } else {
            onDiaryEntrySaved?.invoke(entry, remainingSymptoms, allergens)
        }
    }

    private suspend fun addDiarySymptom(entry: DiaryEntry, symptoms: List<DiarySymptom>, symptomId: Long) {
        val symptom = DiarySymptom(entry.id, symptomId, SYMPTOM_MARK_SEVERITY)
        dao.insertDiarySymptom(symptom)
        onDiaryEntrySaved?.invoke(entry, symptoms + symptom, dao.getAllergensForEntryOnce(entry.id))
    }

    private suspend fun refreshAfterDiarySymptomToggle() {
        refreshSymptomMarks()
        loadCalendar()
    }

    private fun emitRemoteSymptomMark(dateStr: String, note: String, targetUid: String?) {
        val mark = SymptomMark(
            id = newRemoteId(),
            date = dateStr,
            notes = note,
            createdAt = System.currentTimeMillis(),
            targetUid = targetUid,
            stationId = currentStationId()
        )
        onSymptomMarkToggled?.invoke(mark, null)
    }

    private suspend fun toggleLocalSymptomMark(dateStr: String, note: String, targetUid: String?) {
        val existingMark = dao.getSymptomMarkForDate(dateStr, targetUid)
        if (existingMark != null) {
            dao.deleteSymptomMark(existingMark)
            onSymptomMarkToggled?.invoke(null, existingMark.id)
            return
        }

        val mark = SymptomMark(id = newRecordId(), date = dateStr, notes = note, targetUid = targetUid, stationId = currentStationId())
        val id = try {
            dao.insertSymptomMark(mark)
        } catch (e: SQLiteConstraintException) {
            if (e.message?.contains(DiaryDatabase.ONE_SELF_MARK_PER_DATE) != true) throw e
            return
        }
        onSymptomMarkToggled?.invoke(mark.copy(id = id), null)
    }

    fun updateSymptomMarkNote(
        dateStr: String,
        note: String,
        stationId: Int,
        onApplied: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val symptomIds = _monitoredSymptomIds.value
            val primarySymptomId = symptomIds.find { it > 0 }
            if (primarySymptomId != null) {
                if (isRemoteOnlyMode()) {
                    onApplied(false)
                    return@launch
                }
                val entries = dao.getEntriesForDate(dateStr, _activeTargetUid)
                val entry = entries.firstOrNull() ?: run {
                    onApplied(false)
                    return@launch
                }
                val updated = entry.copy(notes = note, stationId = stationId)
                dao.updateEntry(updated)
                onDiaryEntrySaved?.invoke(updated, dao.getDiarySymptomsForEntry(entry.id), dao.getAllergensForEntryOnce(entry.id))
                refreshSymptomMarks()
                onApplied(true)
                return@launch
            }
            val existing = dao.getSymptomMarkForDate(dateStr, _activeTargetUid) ?: run {
                onApplied(false)
                return@launch
            }
            val updated = existing.copy(notes = note, stationId = stationId)
            dao.updateSymptomMark(updated)
            onSymptomMarkToggled?.invoke(updated, null)
            refreshSymptomMarks()
            onApplied(true)
        }
    }

    fun upsertRemoteSymptomMark(mark: SymptomMark) {
        viewModelScope.launch {
            val existing = dao.getSymptomMarkForDate(mark.date, mark.targetUid)
            if (existing == null) {
                try {
                    dao.insertSymptomMark(mark)
                } catch (e: SQLiteConstraintException) {
                    if (e.message?.contains(DiaryDatabase.ONE_SELF_MARK_PER_DATE) != true) throw e
                }
                refreshSymptomMarks()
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
        selectedSymptoms: Map<Long, Int>,
        allergens:        List<AllergenEntry>,
        stationId:        Int
    ) {
        viewModelScope.launch {
            if (isRemoteOnlyMode()) {
                val entryId = existingEntry?.id ?: newRemoteId()
                val entry = (existingEntry ?: DiaryEntry(id = entryId, date = dateStr, targetUid = _activeTargetUid, stationId = stationId)).copy(
                    timeSlot        = timeSlot,
                    hour            = hour,
                    overallSeverity = overallSeverity,
                    notes           = notes,
                    stationId       = stationId
                )
                val symptomRows = selectedSymptoms.map { (sid, sev) ->
                    DiarySymptom(entryId, sid, sev)
                }
                val allergenRows = allergens.map { allergen ->
                    allergen.copy(diaryEntryId = entryId, id = 0)
                }
                onDiaryEntrySaved?.invoke(entry, symptomRows, allergenRows)
                _selectedDay.value = null
                loadCalendar()
                return@launch
            }

            val persistedEntry = existingEntry?.takeIf { candidate ->
                dao.getEntriesForDate(dateStr, _activeTargetUid).any { it.id == candidate.id }
            }

            val entryId: Long
            val entryToSync: DiaryEntry
            if (persistedEntry != null) {
                val updated = persistedEntry.copy(
                    timeSlot        = timeSlot,
                    hour            = hour,
                    overallSeverity = overallSeverity,
                    notes           = notes,
                    stationId       = stationId
                )
                dao.updateEntry(updated)
                entryId = persistedEntry.id
                entryToSync = updated
                dao.deleteDiarySymptomsByEntry(entryId)
                dao.deleteAllergensByEntry(entryId)
            } else {
                val newEntry = (existingEntry ?: DiaryEntry(id = newRecordId(), date = dateStr, stationId = stationId)).copy(
                    date            = dateStr,
                    timeSlot        = timeSlot,
                    hour            = hour,
                    overallSeverity = overallSeverity,
                    notes           = notes,
                    targetUid       = _activeTargetUid,
                    stationId       = stationId
                )
                entryId = dao.insertEntry(newEntry)
                entryToSync = newEntry.copy(id = entryId)
            }
            val symptomRows = selectedSymptoms.map { (sid, sev) ->
                DiarySymptom(entryId, sid, sev)
            }
            val allergenRows = allergens.map { allergen ->
                allergen.copy(diaryEntryId = entryId, id = 0)
            }
            symptomRows.forEach { symptom ->
                dao.insertDiarySymptom(symptom)
            }
            allergenRows.forEach { allergen ->
                dao.insertAllergen(allergen)
            }
            onDiaryEntrySaved?.invoke(entryToSync, symptomRows, allergenRows)
            _selectedDay.value = null
            loadCalendar()
        }
    }

    fun deleteEntry(entry: DiaryEntry) {
        viewModelScope.launch {
            if (isRemoteOnlyMode()) {
                onDiaryEntryDeleted?.invoke(entry.id)
                _selectedDay.value = null
                loadCalendar()
                return@launch
            }
            dao.deleteEntry(entry)
            onDiaryEntryDeleted?.invoke(entry.id)
            _selectedDay.value = null
            loadCalendar()
        }
    }

    private suspend fun refreshSelectedDayQuickMarks(date: String) {
        val current = _selectedDay.value ?: return
        if (current.dateStr != date) return
        val updatedMarks = dao.getQuickMarksForDate(date, _activeTargetUid)
        _selectedDay.value = current.copy(quickMarks = updatedMarks)
    }

    private fun addSelectedDayQuickMark(mark: QuickMark) {
        val current = _selectedDay.value ?: return
        if (current.dateStr != mark.date) return
        _selectedDay.value = current.copy(
            quickMarks = (current.quickMarks + mark).distinctBy { it.id }
        )
    }

    private fun replaceSelectedDayQuickMark(mark: QuickMark) {
        val current = _selectedDay.value ?: return
        if (current.dateStr != mark.date) return
        _selectedDay.value = current.copy(
            quickMarks = current.quickMarks.map { if (it.id == mark.id) mark else it }
        )
    }

    private fun removeSelectedDayQuickMark(mark: QuickMark) {
        val current = _selectedDay.value ?: return
        if (current.dateStr != mark.date) return
        _selectedDay.value = current.copy(
            quickMarks = current.quickMarks.filterNot { it.id == mark.id }
        )
    }

    private suspend fun refreshSymptomMarks() {
        val cacheKey   = "$currentYear-${currentMonth.toString().padStart(2, '0')}"
        val monthStart = "$cacheKey-01"
        val monthEnd   = "$cacheKey-31"
        val symptomIds = _monitoredSymptomIds.value
        if (isRemoteOnlyMode()) {
            _symptomMarkedDates.value = emptySet()
            _localSymptomMarks.value  = emptyList()
        } else if (symptomIds.isNotEmpty()) {
            val specificIds = symptomIds.filter { it > 0 }
            val smDates = if (-1L in symptomIds) {
                try { dao.getMarkedDatesInRange(monthStart, monthEnd, _activeTargetUid).toSet() } catch (_: Exception) { emptySet() }
            } else emptySet()

            val deEntries = if (specificIds.isNotEmpty()) {
                try {
                    dao.getEntriesWithSymptomsInRange(specificIds, monthStart, monthEnd, _activeTargetUid)
                } catch (_: Exception) { emptyList() }
            } else emptyList()

            _symptomMarkedDates.value = smDates + deEntries.map { it.date }.toSet()
            _localSymptomMarks.value  = deEntries.map { entry ->
                SymptomMark(id = entry.id, date = entry.date, notes = entry.notes, createdAt = entry.createdAt, targetUid = entry.targetUid, stationId = entry.stationId)
            }
        } else {
            val marks = try { dao.getSymptomMarksInRange(monthStart, monthEnd, _activeTargetUid) } catch (_: Exception) { emptyList() }
            _symptomMarkedDates.value = marks.map { it.date }.toSet()
            _localSymptomMarks.value  = marks
        }
    }

    private fun loadCalendar() {
        viewModelScope.launch {
            _calendarState.value = CalendarUiState.Loading
            val cacheKey = "$currentYear-${currentMonth.toString().padStart(2, '0')}"

            val oieForMonth = loadOieForMonth(cacheKey)
            syncMedicationStatuses()

            if (_isGuestMode) {
                _localQuickMarkIds.value = emptySet()
                renderEmptyCalendar(oieForMonth)
            } else {
                val datesWithEntries = dao.getDatesWithEntries(cacheKey, _activeTargetUid).toSet()
                val monthQuickMarks = dao.getQuickMarksForMonth(cacheKey, _activeTargetUid)
                _localQuickMarkIds.value = monthQuickMarks.map { it.id }.toSet()
                val quickMarksByDate = monthQuickMarks
                    .groupBy { it.date }
                    .mapValues { (_, marks) -> marks.map { it.icon } }
                val symptomMarks = loadSymptomMarksForMonth(cacheKey)
                val symptomIconsByDate = loadSymptomIconsByDate(cacheKey)
                val medicationData = loadMedicationDataForMonth(cacheKey)

                _symptomMarkedDates.value = symptomMarks.dates
                _localSymptomMarks.value  = symptomMarks.marks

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
        if (_isGuestMode) return
        try {
            val newlyCompletedIds = dao.syncMedicationStatuses(currentDay.value)
            newlyCompletedIds.forEach { id ->
                val targetUid = try { dao.getMedicationEntry(id)?.targetUid } catch (_: Exception) { null }
                MedicationReminderScheduler.cancelReminder(application, id, targetUid)
            }
        } catch (_: Exception) {}
    }

    private fun renderEmptyCalendar(oieForMonth: List<OieMeasurement>) {
        _activeMedicationEntries.value = emptyList()
        _allMedicationEntries.value    = emptyList()
        _symptomMarkedDates.value      = emptySet()
        _localSymptomMarks.value       = emptyList()
        
        val days = buildCalendarDays(
            oieForMonth, emptySet(), emptyMap(), emptyMap(), emptyList(), emptyMap()
        )
        _calendarState.value = CalendarUiState.Ready(
            year       = currentYear,
            month      = currentMonth,
            monthLabel = DateUtils.formatMonthLabel(currentYear, currentMonth),
            days       = days
        )
    }

    private data class SymptomMarksResult(val dates: Set<String>, val marks: List<SymptomMark>)

    private suspend fun loadSymptomMarksForMonth(cacheKey: String): SymptomMarksResult {
        val symptomIds = _monitoredSymptomIds.value
        return if (symptomIds.isNotEmpty()) {
            val specificIds = symptomIds.filter { it > 0 }
            val smDates = if (-1L in symptomIds) {
                try { dao.getMarkedDatesInRange("$cacheKey-01", "$cacheKey-31", _activeTargetUid).toSet() } catch (_: Exception) { emptySet() }
            } else emptySet()

            val deEntries = if (specificIds.isNotEmpty()) {
                try { dao.getEntriesWithSymptomsInRange(specificIds, "$cacheKey-01", "$cacheKey-31", _activeTargetUid) } catch (_: Exception) { emptyList() }
            } else emptyList()

            SymptomMarksResult(
                dates = smDates + deEntries.map { it.date }.toSet(),
                marks = deEntries.map { entry ->
                    SymptomMark(id = entry.id, date = entry.date, notes = entry.notes, createdAt = entry.createdAt, targetUid = entry.targetUid, stationId = entry.stationId)
                }
            )
        } else {
            val rawSymptomMarks = try { dao.getSymptomMarksInRange("$cacheKey-01", "$cacheKey-31", _activeTargetUid) } catch (_: Exception) { emptyList() }
            SymptomMarksResult(dates = rawSymptomMarks.map { it.date }.toSet(), marks = rawSymptomMarks)
        }
    }

    private suspend fun loadSymptomIconsByDate(cacheKey: String): Map<String, List<String>> {
        val monthStart = "$cacheKey-01"
        val monthEnd   = "$cacheKey-31"
        return try {
            val entriesById = dao.getEntriesInRange(monthStart, monthEnd, _activeTargetUid).associateBy { it.id }
            val symptomsById = dao.getAllSymptomsOnce().associateBy { it.id }
            dao.getDiarySymptomsInRange(monthStart, monthEnd, _activeTargetUid)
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
                dao.getMedicationEntriesForMonthTarget(monthStart, monthEnd, _activeTargetUid!!)
            } else {
                dao.getMedicationEntriesForMonthOwn(monthStart, monthEnd)
            }
            val external = _externalMedicationEntries.value.filter { entry ->
                entry.startDate <= monthEnd && (entry.endDate == null || entry.endDate >= monthStart)
            }
            (local + external).distinctBy { it.id }
        } catch (_: Exception) { emptyList() }

        val records = try {
            val local = dao.getAllMedicationsOnce(_activeTargetUid).associateBy { it.id }
            val external = _externalMedicationRecords.value.associateBy { it.id }
            local + external
        } catch (_: Exception) { emptyMap() }

        refreshMedicationLists()
        
        return MedicationDataResult(entries, records)
    }

    private suspend fun refreshMedicationLists() {
        _activeMedicationEntries.value = try {
            if (_activeTargetUid != null) dao.getActiveMedicationEntriesTarget(_activeTargetUid!!) else dao.getActiveMedicationEntriesOwn()
        } catch (_: Exception) { emptyList() }

        _allMedicationEntries.value = try {
            if (_activeTargetUid != null) dao.getAllMedicationEntriesTarget(_activeTargetUid!!) else dao.getAllMedicationEntriesOwn()
        } catch (_: Exception) { emptyList() }
    }

    private fun isRemoteOnlyMode(): Boolean = _isGuestMode

    private fun newRemoteId(): Long = newRecordId()

    companion object {
        const val SYMPTOM_MARK_SEVERITY = 7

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
                        name     = record.name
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
