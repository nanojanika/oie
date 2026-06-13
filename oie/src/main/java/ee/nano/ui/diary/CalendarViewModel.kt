package ee.nano.ui.diary

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

private fun todayDateStr(): String {
    val c = Calendar.getInstance()
    return "%04d-%02d-%02d".format(
        c.get(Calendar.YEAR),
        c.get(Calendar.MONTH) + 1,
        c.get(Calendar.DAY_OF_MONTH)
    )
}

data class MedicationDayInfo(
    val entryId:  Long,
    val category: MedicationCategory,
    val status:   MedicationStatus,
    val name:     String
)

data class CalendarDay(
    val dateStr: String = "",
    val dayNum: Int = 0,
    val oieMaxSeverity: OieSeverity = OieSeverity.NONE,
    val hasDiaryEntry: Boolean = false,
    val isToday: Boolean = false,
    val isPadding: Boolean = false,
    val quickMarkIcons: List<String> = emptyList(),
    val activeMedications: List<MedicationDayInfo> = emptyList()
)

sealed class CalendarUiState {
    object Loading : CalendarUiState()
    data class Ready(
        val year: Int,
        val month: Int,
        val monthLabel: String,
        val days: List<CalendarDay>
    ) : CalendarUiState()
}

data class DiaryInitialData(
    val dateStr: String,
    val displayDate: String,
    val existingEntry: DiaryEntry?,
    val initialSelectedSymptoms: Map<Long, Int>,
    val initialAllergens: List<AllergenEntry>,
    val oieSummary: List<OieMeasurement>,
    val quickMarks: List<QuickMark> = emptyList(),
    val activeMedications: List<MedicationDayInfo> = emptyList()
)

class CalendarViewModel(application: Application) : AndroidViewModel(application) {

    private val db         = DiaryDatabase.getInstance(application)
    private val dao        = db.diaryDao()
    private val oieRepo = OieRepository()

    private val _calendarState = MutableStateFlow<CalendarUiState>(CalendarUiState.Loading)
    val calendarState: StateFlow<CalendarUiState> = _calendarState

    private val _selectedDay = MutableStateFlow<DiaryInitialData?>(null)
    val selectedDay: StateFlow<DiaryInitialData?> = _selectedDay

    val allSymptoms: StateFlow<List<SymptomRecord>> = dao.getAllSymptoms()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val allCustomIcons: StateFlow<List<CustomIcon>> = dao.getAllCustomIcons()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val allMedications: StateFlow<List<MedicationRecord>> = dao.getAllMedications()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _activeMedicationEntries = MutableStateFlow<List<MedicationEntry>>(emptyList())
    val activeMedicationEntries: StateFlow<List<MedicationEntry>> = _activeMedicationEntries

    private val _takenEntryIdsToday = MutableStateFlow<Set<Long>>(emptySet())
    val takenEntryIdsToday: StateFlow<Set<Long>> = _takenEntryIdsToday

    var onMedicationTakenToggled: ((MedicationTakenLog?, Long?) -> Unit)? = null

    var onMedicationEntryInserted: ((MedicationEntry) -> Unit)? = null
    var onMedicationEntryUpdated: ((MedicationEntry) -> Unit)? = null
    var onMedicationEntryDeleted: ((Long, String?) -> Unit)? = null
    var onMedicationRecordInserted: ((MedicationRecord) -> Unit)? = null

    private var _activeTargetUid: String? = null

    fun setActiveTargetUid(uid: String?) {
        if (_activeTargetUid != uid) {
            _activeTargetUid = uid
            loadCalendar()
        }
    }

    private var _isGuestMode: Boolean = false

    fun setGuestMode(enabled: Boolean) {
        if (_isGuestMode == enabled) return
        _isGuestMode = enabled
        loadCalendar()
    }

    private val _symptomMarkedDates = MutableStateFlow<Set<String>>(emptySet())
    val symptomMarkedDates: StateFlow<Set<String>> = _symptomMarkedDates

    private val _localSymptomMarks = MutableStateFlow<List<SymptomMark>>(emptyList())
    val localSymptomMarks: StateFlow<List<SymptomMark>> = _localSymptomMarks

    var onSymptomMarkToggled: ((SymptomMark?, Long?) -> Unit)? = null

    var onRemoteSymptomMarkDelete: ((Long) -> Unit)? = null

    private var currentYear:  Int
    private var currentMonth: Int

    private val oieCache = mutableMapOf<String, List<OieMeasurement>>()

    init {
        val cal = Calendar.getInstance()
        currentYear  = cal.get(Calendar.YEAR)
        currentMonth = cal.get(Calendar.MONTH) + 1
        loadCalendar()
        viewModelScope.launch { refreshTakenToday() }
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

    fun selectDay(dateStr: String) {
        viewModelScope.launch {
            val existingEntry = dao.getEntriesForDate(dateStr).firstOrNull()

            val selectedSymptoms: Map<Long, Int> = if (existingEntry != null)
                dao.getDiarySymptomsForEntry(existingEntry.id).associate { it.symptomId to it.severity }
            else emptyMap()

            val allergens = if (existingEntry != null)
                dao.getAllergensForEntryOnce(existingEntry.id)
            else emptyList()

            val cacheKey = dateStr.take(7)
            val oieForDay = (oieCache[cacheKey] ?: emptyList())
                .filter { it.measured.startsWith(dateStr) }

            val quickMarks = dao.getQuickMarksForDate(dateStr)

            val medicationEntries = try {
                dao.getMedicationEntriesForDate(dateStr)
            } catch (_: Exception) { emptyList() }
            val medicationRecords = try {
                dao.getAllMedicationsOnce().associateBy { it.id }
            } catch (_: Exception) { emptyMap() }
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
                displayDate            = formatDisplayDate(dateStr),
                existingEntry          = existingEntry,
                initialSelectedSymptoms = selectedSymptoms,
                initialAllergens       = allergens,
                oieSummary          = oieForDay,
                quickMarks             = quickMarks,
                activeMedications      = activeMedications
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
            val insertedId = dao.insertMedicationEntry(entry)
            val entryWithId = entry.copy(id = insertedId)
            if (entry.reminderEnabled) {
                val name = dao.getAllMedicationsOnce().find { it.id == entry.medicationId }?.name ?: ""
                MedicationReminderScheduler.scheduleReminder(getApplication(), entryWithId, name)
            }
            onMedicationEntryInserted?.invoke(entryWithId)
            loadCalendar()
            refreshActiveMedicationEntries()
        }
    }

    fun updateMedicationEntry(entry: MedicationEntry) {
        viewModelScope.launch {
            dao.updateMedicationEntry(entry)
            MedicationReminderScheduler.cancelReminder(getApplication(), entry.id)
            if (entry.reminderEnabled) {
                val name = dao.getAllMedicationsOnce().find { it.id == entry.medicationId }?.name ?: ""
                MedicationReminderScheduler.scheduleReminder(getApplication(), entry, name)
            }
            onMedicationEntryUpdated?.invoke(entry)
            loadCalendar()
            refreshActiveMedicationEntries()
        }
    }

    fun deleteMedicationEntry(entry: MedicationEntry) {
        viewModelScope.launch {
            dao.deleteMedicationEntry(entry)
            MedicationReminderScheduler.cancelReminder(getApplication(), entry.id)
            onMedicationEntryDeleted?.invoke(entry.id, entry.targetUid)
            loadCalendar()
            refreshActiveMedicationEntries()
        }
    }

    fun deleteMedicationEntryLocal(id: Long) {
        viewModelScope.launch {
            dao.deleteMedicationEntryById(id)
            MedicationReminderScheduler.cancelReminder(getApplication(), id)
            loadCalendar()
            refreshActiveMedicationEntries()
        }
    }

    fun insertMedicationRecord(medication: MedicationRecord) {
        viewModelScope.launch {
            val insertedId = dao.insertMedication(medication)
            onMedicationRecordInserted?.invoke(medication.copy(id = insertedId))
        }
    }

    fun markMedicationTakenToday(entryId: Long) {
        viewModelScope.launch {
            val today    = todayDateStr()
            val existing = dao.getMedicationTakenLogForDate(entryId, today)
            if (existing == null) {
                val log = MedicationTakenLog(medicationEntryId = entryId, date = today)
                val id  = dao.insertMedicationTakenLog(log)
                val inserted = log.copy(id = id)
                onMedicationTakenToggled?.invoke(inserted, null)
            }
            refreshTakenToday()
        }
    }

    fun unmarkMedicationTakenToday(entryId: Long) {
        viewModelScope.launch {
            val today    = todayDateStr()
            val existing = dao.getMedicationTakenLogForDate(entryId, today)
            if (existing != null) {
                dao.deleteMedicationTakenLog(existing)
                onMedicationTakenToggled?.invoke(null, existing.id)
            }
            refreshTakenToday()
        }
    }

    fun markMedicationTakenForDate(entryId: Long, date: String) {
        viewModelScope.launch {
            val existing = dao.getMedicationTakenLogForDate(entryId, date)
            if (existing == null) {
                val log = MedicationTakenLog(medicationEntryId = entryId, date = date)
                val id  = dao.insertMedicationTakenLog(log)
                val inserted = log.copy(id = id)
                onMedicationTakenToggled?.invoke(inserted, null)
            }
            if (date == todayDateStr()) refreshTakenToday()
        }
    }

    fun unmarkMedicationTakenForDate(entryId: Long, date: String) {
        viewModelScope.launch {
            val existing = dao.getMedicationTakenLogForDate(entryId, date)
            if (existing != null) {
                dao.deleteMedicationTakenLog(existing)
                onMedicationTakenToggled?.invoke(null, existing.id)
            }
            if (date == todayDateStr()) refreshTakenToday()
        }
    }

    fun deleteAllTakenLogsInRange(entryId: Long, startDate: String, endDate: String) {
        viewModelScope.launch {
            val logs = dao.getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate)
            logs.forEach { log ->
                dao.deleteMedicationTakenLog(log)
                onMedicationTakenToggled?.invoke(null, log.id)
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
            dao.getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate)
        } catch (_: Exception) { emptyList() }

    suspend fun loadTakenLogsForDate(date: String): List<MedicationTakenLog> =
        try {
            dao.getMedicationTakenLogsForDate(date)
        } catch (_: Exception) { emptyList() }

    fun adoptRemoteMedicationEntry(entry: MedicationEntry) {
        viewModelScope.launch {
            try {
                val insertedId = dao.insertMedicationEntry(entry.copy(id = 0))
                val localEntry = entry.copy(id = insertedId)
                if (localEntry.reminderEnabled && localEntry.status == MedicationStatus.ACTIVE) {
                    val name = dao.getAllMedicationsOnce().find { it.id == localEntry.medicationId }?.name ?: ""
                    if (name.isNotEmpty()) {
                        MedicationReminderScheduler.scheduleReminder(getApplication(), localEntry, name)
                    }
                }
                loadCalendar()
                refreshActiveMedicationEntries()
            } catch (e: Exception) {
                android.util.Log.w("CalendarViewModel", "adoptRemoteMedicationEntry failed: ${e.message}")
            }
        }
    }

    fun markRemoteEntryTakenToday(remoteEntryId: Long, takenByUid: String? = null) {
        val log = MedicationTakenLog(
            id                = System.currentTimeMillis(),
            medicationEntryId = remoteEntryId,
            date              = todayDateStr(),
            takenByUid        = takenByUid
        )
        onMedicationTakenToggled?.invoke(log, null)
        _takenEntryIdsToday.value = _takenEntryIdsToday.value + remoteEntryId
    }

    fun unmarkRemoteEntryTakenToday(remoteEntryId: Long, remoteLogId: Long) {
        onMedicationTakenToggled?.invoke(null, remoteLogId)
        _takenEntryIdsToday.value = _takenEntryIdsToday.value - remoteEntryId
    }

    private suspend fun refreshTakenToday() {
        val logs = dao.getMedicationTakenLogsForDate(todayDateStr())
        _takenEntryIdsToday.value = logs.map { it.medicationEntryId }.toSet()
    }

    private suspend fun refreshActiveMedicationEntries() {
        _activeMedicationEntries.value = try {
            if (_activeTargetUid != null) {
                dao.getActiveMedicationEntriesTarget(_activeTargetUid!!)
            } else {
                dao.getActiveMedicationEntriesOwn()
            }
        } catch (_: Exception) { emptyList() }
        refreshTakenToday()
    }

    fun insertQuickMark(date: String, timeSlot: TimeSlot, hour: Int?, icon: String) {
        viewModelScope.launch {
            dao.insertQuickMark(
                QuickMark(date = date, timeSlot = timeSlot, hour = hour, icon = icon)
            )
            loadCalendar()
            refreshSelectedDayQuickMarks(date)
        }
    }

    fun deleteQuickMark(mark: QuickMark) {
        viewModelScope.launch {
            dao.deleteQuickMark(mark)
            loadCalendar()
            refreshSelectedDayQuickMarks(mark.date)
        }
    }

    fun toggleSymptomMark(dateStr: String, note: String = "", targetUid: String? = null) {
        viewModelScope.launch {
            val existing = dao.getSymptomMarkForDate(dateStr)
            if (existing != null) {
                dao.deleteSymptomMark(existing)
                onSymptomMarkToggled?.invoke(null, existing.id)
            } else {
                val newMark = SymptomMark(date = dateStr, notes = note)
                val id      = dao.insertSymptomMark(newMark)
                onSymptomMarkToggled?.invoke(newMark.copy(id = id), null)
            }
            refreshSymptomMarks()
        }
    }

    fun updateSymptomMarkNote(dateStr: String, note: String) {
        viewModelScope.launch {
            val existing = dao.getSymptomMarkForDate(dateStr) ?: return@launch
            val updated = existing.copy(notes = note)
            dao.updateSymptomMark(updated)
            onSymptomMarkToggled?.invoke(updated, null)
            refreshSymptomMarks()
        }
    }

    fun upsertRemoteSymptomMark(mark: SymptomMark) {
        viewModelScope.launch {
            val existing = dao.getSymptomMarkForDate(mark.date)
            if (existing == null) {
                dao.insertSymptomMark(mark)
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
        allergens:        List<AllergenEntry>
    ) {
        viewModelScope.launch {
            val entryId: Long
            if (existingEntry != null) {
                val updated = existingEntry.copy(
                    timeSlot        = timeSlot,
                    hour            = hour,
                    overallSeverity = overallSeverity,
                    notes           = notes
                )
                dao.updateEntry(updated)
                entryId = existingEntry.id
                dao.deleteDiarySymptomsByEntry(entryId)
                dao.deleteAllergensByEntry(entryId)
            } else {
                entryId = dao.insertEntry(
                    DiaryEntry(
                        date            = dateStr,
                        timeSlot        = timeSlot,
                        hour            = hour,
                        overallSeverity = overallSeverity,
                        notes           = notes
                    )
                )
            }
            selectedSymptoms.forEach { (sid, sev) ->
                dao.insertDiarySymptom(DiarySymptom(entryId, sid, sev))
            }
            allergens.forEach { a ->
                dao.insertAllergen(a.copy(diaryEntryId = entryId, id = 0))
            }
            _selectedDay.value = null
            loadCalendar()
        }
    }

    fun deleteEntry(entry: DiaryEntry) {
        viewModelScope.launch {
            dao.deleteEntry(entry)
            _selectedDay.value = null
            loadCalendar()
        }
    }

    private suspend fun refreshSelectedDayQuickMarks(date: String) {
        val current = _selectedDay.value ?: return
        if (current.dateStr != date) return
        val updatedMarks = dao.getQuickMarksForDate(date)
        _selectedDay.value = current.copy(quickMarks = updatedMarks)
    }

    private suspend fun refreshSymptomMarks() {
        val cacheKey   = "$currentYear-${currentMonth.toString().padStart(2, '0')}"
        val monthStart = "$cacheKey-01"
        val monthEnd   = "$cacheKey-31"
        val marks = try { dao.getSymptomMarksInRange(monthStart, monthEnd) } catch (_: Exception) { emptyList() }
        _symptomMarkedDates.value = marks.map { it.date }.toSet()
        _localSymptomMarks.value  = marks
    }

    private fun loadCalendar() {
        viewModelScope.launch {
            _calendarState.value = CalendarUiState.Loading
            val cacheKey = "$currentYear-${currentMonth.toString().padStart(2, '0')}"

            if (!oieCache.containsKey(cacheKey)) {
                oieCache[cacheKey] = try {
                    oieRepo.getOieDataForMonth(currentYear, currentMonth)
                } catch (_: Exception) { emptyList() }
            }
            val oieForMonth = oieCache[cacheKey] ?: emptyList()

            val datesWithEntries: Set<String>
            val quickMarksByDate: Map<String, List<String>>
            val symptomDates:     Set<String>
            val symptomMarksList: List<SymptomMark>
            val medicationEntries: List<MedicationEntry>
            val medicationRecords: Map<Long, MedicationRecord>

            if (_isGuestMode) {
                datesWithEntries  = emptySet()
                quickMarksByDate  = emptyMap()
                symptomDates      = emptySet()
                symptomMarksList  = emptyList()
                medicationEntries = emptyList()
                medicationRecords = emptyMap()
                _activeMedicationEntries.value = emptyList()
            } else {
                datesWithEntries = dao.getDatesWithEntries(cacheKey).toSet()

                quickMarksByDate = dao
                    .getQuickMarksForMonth(cacheKey)
                    .groupBy { it.date }
                    .mapValues { (_, marks) -> marks.map { it.icon } }

                val rawSymptomMarks = try {
                    dao.getSymptomMarksInRange("$cacheKey-01", "$cacheKey-31")
                } catch (_: Exception) { emptyList() }
                symptomDates     = rawSymptomMarks.map { it.date }.toSet()
                symptomMarksList = rawSymptomMarks

                val monthStart = "$cacheKey-01"
                val monthEnd   = "$cacheKey-31"
                medicationEntries = try {
                    if (_activeTargetUid != null) {
                        dao.getMedicationEntriesForMonthTarget(monthStart, monthEnd, _activeTargetUid!!)
                    } else {
                        dao.getMedicationEntriesForMonthOwn(monthStart, monthEnd)
                    }
                } catch (_: Exception) { emptyList() }
                medicationRecords = try {
                    dao.getAllMedicationsOnce().associateBy { it.id }
                } catch (_: Exception) { emptyMap() }

                _activeMedicationEntries.value = try {
                    if (_activeTargetUid != null) {
                        dao.getActiveMedicationEntriesTarget(_activeTargetUid!!)
                    } else {
                        dao.getActiveMedicationEntriesOwn()
                    }
                } catch (_: Exception) { emptyList() }
            }

            _symptomMarkedDates.value = symptomDates
            _localSymptomMarks.value  = symptomMarksList

            val days = buildCalendarDays(
                oieForMonth,
                datesWithEntries,
                quickMarksByDate,
                medicationEntries,
                medicationRecords
            )
            _calendarState.value = CalendarUiState.Ready(
                year       = currentYear,
                month      = currentMonth,
                monthLabel = formatMonthLabel(currentYear, currentMonth),
                days       = days
            )
        }
    }

    private fun buildCalendarDays(
        oieData:         List<OieMeasurement>,
        datesWithEntries:   Set<String>,
        quickMarksByDate:   Map<String, List<String>> = emptyMap(),
        medicationEntries:  List<MedicationEntry>     = emptyList(),
        medicationRecords:  Map<Long, MedicationRecord> = emptyMap()
    ): List<CalendarDay> {
        val todayStr = Calendar.getInstance().let { c ->
            "${c.get(Calendar.YEAR)}-" +
            "${(c.get(Calendar.MONTH) + 1).toString().padStart(2, '0')}-" +
            "${c.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')}"
        }

        val cal = Calendar.getInstance()
        cal.set(currentYear, currentMonth - 1, 1)

        val firstDow     = cal.get(Calendar.DAY_OF_WEEK)
        val startOffset  = (firstDow + 5) % 7
        val daysInMonth  = cal.getActualMaximum(Calendar.DAY_OF_MONTH)

        val oieByDate = oieData
            .groupBy { it.measured.take(10) }
            .mapValues { (_, readings) ->
                val maxVal = readings.maxOfOrNull { it.value.toFloatOrNull() ?: 0f } ?: 0f
                OieSeverity.fromValue(maxVal.toString())
            }

        val cells = mutableListOf<CalendarDay>()

        repeat(startOffset) { cells += CalendarDay(isPadding = true) }

        for (day in 1..daysInMonth) {
            val dateStr = "$currentYear-" +
                          "${currentMonth.toString().padStart(2,'0')}-" +
                          "${day.toString().padStart(2,'0')}"

            val activeMeds = medicationEntries
                .filter { entry ->
                    dateStr >= entry.startDate &&
                    (entry.endDate == null || dateStr <= entry.endDate)
                }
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
                activeMedications  = activeMeds
            )
        }

        val trailing = (7 - cells.size % 7) % 7
        repeat(trailing) { cells += CalendarDay(isPadding = true) }

        return cells
    }

    private val estonianMonths = listOf(
        "jaanuar", "veebruar", "märts", "aprill", "mai", "juuni",
        "juuli", "august", "september", "oktoober", "november", "detsember"
    )

    private fun formatMonthLabel(year: Int, month: Int): String =
        "${estonianMonths.getOrElse(month - 1) { month.toString() }} $year"

    private fun formatDisplayDate(iso: String): String {
        if (iso.length < 10) return iso
        val p = iso.split("-")
        if (p.size < 3) return iso
        val monthName = estonianMonths.getOrElse(p[1].toIntOrNull()?.minus(1) ?: -1) { p[1] }
        return "${p[2].trimStart('0')}. $monthName ${p[0]}"
    }
}
