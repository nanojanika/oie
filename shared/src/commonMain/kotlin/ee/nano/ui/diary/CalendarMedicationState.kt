package ee.nano.ui.diary

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.RemovedMedicationCourse
import ee.nano.domain.model.isCompletedOneDayCourse
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.usecase.DeleteMedicationCourseUseCase
import ee.nano.domain.usecase.DeleteMedicationRecordUseCase
import ee.nano.domain.usecase.DeleteTakenLogsInRangeUseCase
import ee.nano.domain.usecase.MarkMedicationTakenUseCase
import ee.nano.domain.usecase.RestoreMedicationCourseUseCase
import ee.nano.domain.usecase.SaveMedicationCourseUseCase
import ee.nano.domain.usecase.SaveMedicationRecordUseCase
import ee.nano.domain.usecase.SyncMedicationStatusesUseCase
import ee.nano.domain.usecase.UpdateMedicationEntryUseCase
import ee.nano.util.AppLog
import ee.nano.util.fallbackOnError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

internal class CalendarMedicationState(
    private val scope: CoroutineScope,
    private val session: CalendarSession,
    private val medications: IMedicationRepository,
    private val reminderScheduler: IMedicationReminderScheduler,
    private val saveMedicationCourse: SaveMedicationCourseUseCase,
    private val markTaken: MarkMedicationTakenUseCase,
    private val writes: MedicationWrites,
    private val profileStore: IUserProfileRepository,
    private val todayProvider: () -> String,
    private val remoteWrites: RemoteWriteRouter,
    private val onDayChanged: (previous: String, today: String) -> Unit,
    private val onTakenLogsChanged: () -> Unit = {}
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    val allMedications: StateFlow<List<MedicationRecord>> = session.activeTargetUidFlow
        .flatMapLatest { uid -> medications.getAllMedications(uid) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5.seconds), emptyList())

    private val _activeMedicationEntries = MutableStateFlow<List<MedicationEntry>>(emptyList())
    val activeMedicationEntries: StateFlow<List<MedicationEntry>> = _activeMedicationEntries.asStateFlow()

    private val _allMedicationEntries = MutableStateFlow<List<MedicationEntry>>(emptyList())
    val allMedicationEntries: StateFlow<List<MedicationEntry>> = _allMedicationEntries.asStateFlow()

    private val _takenEntryIdsToday = MutableStateFlow<Set<Long>>(emptySet())
    val takenEntryIdsToday: StateFlow<Set<Long>> = _takenEntryIdsToday.asStateFlow()

    private val _takenTodayBy = MutableStateFlow<Map<Long, String?>>(emptyMap())
    val takenTodayBy: StateFlow<Map<Long, String?>> = _takenTodayBy.asStateFlow()

    private val _currentDay = MutableStateFlow(todayProvider())
    val currentDay: StateFlow<String> = _currentDay.asStateFlow()

    private val _externalMedicationEntries = MutableStateFlow<List<MedicationEntry>>(emptyList())
    private val _externalMedicationRecords = MutableStateFlow<List<MedicationRecord>>(emptyList())

    val externalMedicationEntries: List<MedicationEntry> get() = _externalMedicationEntries.value
    val externalMedicationRecords: List<MedicationRecord> get() = _externalMedicationRecords.value

    fun setExternalMedicationData(entries: List<MedicationEntry>, records: List<MedicationRecord>) {
        if (_externalMedicationEntries.value == entries && _externalMedicationRecords.value == records) return
        _externalMedicationEntries.value = entries
        _externalMedicationRecords.value = records
        session.reload()
    }

    fun insertMedicationEntry(entry: MedicationEntry, record: MedicationRecord?, onSaved: (MedicationEntry) -> Unit = {}) {
        scope.launch {
            try {
                saveNewMedicationEntry(entry, record, onSaved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w("CalendarViewModel", "insertMedicationEntry failed", e)
            }
        }
    }

    private suspend fun saveNewMedicationEntry(requested: MedicationEntry, record: MedicationRecord?, onSaved: (MedicationEntry) -> Unit) {
        var saved: MedicationEntry? = null
        val problems = saveMedicationCourse(
            requested,
            record,
            targetUid = { session.activeTargetUid },
            personName = { session.activeTargetName ?: profileStore.get().nickname },
            onSaved = { saved = it }
        )
        if (problems.isNotEmpty()) {
            AppLog.w("CalendarViewModel", "insertMedicationEntry refused: $problems")
            return
        }
        session.reload()
        refreshActiveMedicationEntries()
        refreshAllMedicationEntries()
        saved?.let(onSaved)
    }

    fun updateMedicationEntry(edited: MedicationEntry) {
        val targetUid = session.activeTargetUid
        scope.launch {
            val problems = writes.updateMedicationEntry(edited, targetUid, personName = { session.activeTargetName ?: profileStore.get().nickname })
            if (problems.isNotEmpty()) {
                AppLog.w("CalendarViewModel", "updateMedicationEntry refused: $problems")
                return@launch
            }
            reloadAfterCourseChange()
        }
    }

    fun deleteMedicationEntry(entry: MedicationEntry, onRemoved: (RemovedMedicationCourse) -> Unit = {}) {
        val targetUid = session.activeTargetUid
        scope.launch {
            val removed = writes.deleteMedicationCourse.deleteRestorably(entry, targetUid)
            reloadAfterCourseChange()
            onTakenLogsChanged()
            removed?.let(onRemoved)
        }
    }

    fun restoreMedicationCourse(removed: RemovedMedicationCourse, onApplied: (Boolean) -> Unit) {
        scope.launch {
            val applied = try {
                writes.restoreMedicationCourse(removed, ::personName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w("CalendarViewModel", "medication course restore failed", e)
                false
            }
            if (applied) {
                reloadAfterCourseChange()
                onTakenLogsChanged()
            }
            onApplied(applied)
        }
    }

    fun deleteMedicationEntryLocal(id: Long) {
        scope.launch {
            writes.deleteMedicationCourse.deleteLocalCopy(id)
            reloadAfterCourseChange()
        }
    }

    fun insertMedicationRecord(medication: MedicationRecord) {
        val targetUid = session.activeTargetUid
        scope.launch { writes.saveMedicationRecord(medication, targetUid) }
    }

    fun updateMedicationRecord(record: MedicationRecord) {
        val targetUid = session.activeTargetUid
        scope.launch { writes.saveMedicationRecord.update(record, targetUid) }
    }

    fun deleteMedicationRecord(record: MedicationRecord) {
        val targetUid = session.activeTargetUid
        scope.launch {
            writes.deleteMedicationRecord(record, targetUid)
            reloadAfterCourseChange()
        }
    }

    private suspend fun reloadAfterCourseChange() {
        session.reload()
        refreshActiveMedicationEntries()
        refreshAllMedicationEntries()
    }

    fun markMedicationTaken(entryId: Long, date: String) {
        val targetUid = session.activeTargetUid
        scope.launch {
            if (date == currentDay.value) updateCurrentDayIfNeeded()
            var courseCompleted = false
            markTaken(
                entryId,
                date,
                targetUid,
                takenByUid = { profileStore.get().firebaseUid },
                onCourseCompleted = { completed ->
                    reminderScheduler.cancelReminder(completed)
                    courseCompleted = true
                }
            )
            if (date == currentDay.value) refreshTakenToday()
            onTakenLogsChanged()
            if (courseCompleted) refreshCoursesInPlace()
        }
    }

    private suspend fun refreshCoursesInPlace() {
        refreshMedicationLists()
        session.refreshInPlace()
    }

    fun unmarkMedicationTaken(entryId: Long, date: String, syncedDose: Boolean = false) {
        val targetUid = session.activeTargetUid
        scope.launch {
            if (date == currentDay.value) updateCurrentDayIfNeeded()
            val uncompletes = uncompletesOneDayCourse(entryId)
            writes.deleteTakenLogsInRange(entryId, date, date, targetUid, ::personName)
            if (syncedDose) writes.deleteTakenLogsInRange.reopenAfterSyncedUndo(entryId, date, targetUid, ::personName)
            if (uncompletes) refreshCoursesInPlace()
            if (date == currentDay.value) refreshTakenToday()
            onTakenLogsChanged()
        }
    }

    private fun uncompletesOneDayCourse(entryId: Long): Boolean =
        _allMedicationEntries.value.any { it.id == entryId && it.isCompletedOneDayCourse() }

    private fun personName(): String = session.activeTargetName ?: profileStore.get().nickname

    fun deleteAllTakenLogsInRange(entryId: Long, startDate: String, endDate: String) {
        val targetUid = session.activeTargetUid
        scope.launch {
            val uncompletes = uncompletesOneDayCourse(entryId)
            writes.deleteTakenLogsInRange(entryId, startDate, endDate, targetUid, ::personName)
            if (uncompletes) refreshCoursesInPlace()
            refreshTakenToday()
            onTakenLogsChanged()
        }
    }

    suspend fun loadTakenLogsForEntryInRange(
        entryId: Long,
        startDate: String,
        endDate: String
    ): List<MedicationTakenLog> =
        fallbackOnError(emptyList(), "Medication courses for the day sheet") {
            medications.getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, session.activeTargetUid)
        }

    suspend fun loadTakenLogsForDate(date: String): List<MedicationTakenLog> =
        fallbackOnError(emptyList(), "Medication records for the day sheet") {
            medications.getMedicationTakenLogsForDate(date, session.activeTargetUid)
        }

    suspend fun loadTakenLogsInRange(startDate: String, endDate: String): List<MedicationTakenLog> =
        fallbackOnError(emptyList(), "Taken logs for the day sheet") {
            medications.getMedicationTakenLogsInRange(startDate, endDate, session.activeTargetUid)
        }

    fun markRemoteEntryTakenToday(remoteEntryId: Long, takenByUid: String?, date: String) {
        if (!markTaken.canMarkOn(date)) return
        if (date == currentDay.value) updateCurrentDayIfNeeded()
        remoteWrites.uploadTakenFactOnce(markTaken.stampedFact(remoteEntryId, date, takenByUid), session.activeTargetUid)
        if (date == currentDay.value) {
            _takenEntryIdsToday.update { it + remoteEntryId }
            _takenTodayBy.update { it + (remoteEntryId to takenByUid) }
        }
    }

    fun markPersonEntryTaken(canonicalEntryId: Long, date: String, takenByUid: String?, targetUid: String) {
        if (!markTaken.canMarkOn(date)) return
        remoteWrites.uploadTakenFactOnce(markTaken.stampedFact(canonicalEntryId, date, takenByUid), targetUid)
    }

    fun unmarkRemoteEntryTakenToday(remoteEntryId: Long, remoteLogId: Long, date: String) {
        remoteWrites.deleteMedicationTakenLogRemote(remoteLogId, session.activeTargetUid)
        if (date == currentDay.value) {
            _takenEntryIdsToday.update { it - remoteEntryId }
            _takenTodayBy.update { it - remoteEntryId }
        }
    }

    suspend fun refreshTakenToday() {
        updateCurrentDayIfNeeded()
        val logs = medications.getMedicationTakenLogsForDate(currentDay.value, session.activeTargetUid)
        _takenEntryIdsToday.value = logs.map { it.medicationEntryId }.toSet()
        _takenTodayBy.value = logs.associate { it.medicationEntryId to it.takenByUid }
    }

    fun updateCurrentDayIfNeeded(): Boolean {
        val today = todayProvider()
        val previous = _currentDay.value
        if (today == previous) return false
        _takenEntryIdsToday.value = emptySet()
        _takenTodayBy.value = emptyMap()
        _currentDay.value = today
        onDayChanged(previous, today)
        return true
    }

    private suspend fun refreshActiveMedicationEntries() {
        reloadActiveMedicationEntries()
        refreshTakenToday()
    }

    private suspend fun reloadActiveMedicationEntries() {
        _activeMedicationEntries.value = fallbackOnError(emptyList(), "Active medication courses") {
            val today = currentDay.value
            forActiveTarget({ medications.getActiveMedicationEntriesTarget(it, today) }, { medications.getActiveMedicationEntriesOwn(today) })
        }
    }

    private suspend fun refreshAllMedicationEntries() {
        _allMedicationEntries.value = fallbackOnError(emptyList(), "All medication courses") {
            forActiveTarget(medications::getAllMedicationEntriesTarget, medications::getAllMedicationEntriesOwn)
        }
    }

    private suspend fun <T> forActiveTarget(target: suspend (String) -> T, own: suspend () -> T): T {
        val targetUid = session.activeTargetUid
        return if (targetUid != null) target(targetUid) else own()
    }

    suspend fun syncMedicationStatuses() {
        withContext(NonCancellable) { syncMedicationStatusesNow() }
        currentCoroutineContext().ensureActive()
    }

    private val syncStatuses = SyncMedicationStatusesUseCase(medications, reminderScheduler, remoteWrites)

    private suspend fun syncMedicationStatusesNow() = syncStatuses(currentDay.value)

    suspend fun reloadAfterExternalTaken() {
        refreshActiveMedicationEntries()
        refreshAllMedicationEntries()
    }

    suspend fun refreshMedicationLists() {
        reloadActiveMedicationEntries()
        refreshAllMedicationEntries()
    }
}

internal class MedicationWrites(
    val updateMedicationEntry: UpdateMedicationEntryUseCase,
    val deleteMedicationCourse: DeleteMedicationCourseUseCase,
    val restoreMedicationCourse: RestoreMedicationCourseUseCase,
    val saveMedicationRecord: SaveMedicationRecordUseCase,
    val deleteMedicationRecord: DeleteMedicationRecordUseCase,
    val deleteTakenLogsInRange: DeleteTakenLogsInRangeUseCase,
)
