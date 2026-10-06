package ee.nano.ui.diary

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.medicationTakenFactId
import ee.nano.domain.model.newRecordId
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.domain.usecase.MarkMedicationTakenUseCase
import ee.nano.domain.usecase.SaveMedicationCourseUseCase
import ee.nano.util.AppLog
import ee.nano.util.fallbackOnError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class CalendarMedicationState(
    private val scope: CoroutineScope,
    private val session: CalendarSession,
    private val medications: IMedicationRepository,
    private val reminderScheduler: IMedicationReminderScheduler,
    private val saveMedicationCourse: SaveMedicationCourseUseCase,
    private val markTaken: MarkMedicationTakenUseCase,
    private val profileStore: IUserProfileRepository,
    private val todayProvider: () -> String,
    private val remoteWrites: RemoteWriteRouter,
    private val onDayChanged: (previous: String, today: String) -> Unit
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    val allMedications: StateFlow<List<MedicationRecord>> = session.activeTargetUidFlow
        .flatMapLatest { uid -> medications.getAllMedications(uid) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _activeMedicationEntries = MutableStateFlow<List<MedicationEntry>>(emptyList())
    val activeMedicationEntries: StateFlow<List<MedicationEntry>> = _activeMedicationEntries.asStateFlow()

    private val _allMedicationEntries = MutableStateFlow<List<MedicationEntry>>(emptyList())
    val allMedicationEntries: StateFlow<List<MedicationEntry>> = _allMedicationEntries.asStateFlow()

    private val _takenEntryIdsToday = MutableStateFlow<Set<Long>>(emptySet())
    val takenEntryIdsToday: StateFlow<Set<Long>> = _takenEntryIdsToday.asStateFlow()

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

    fun insertMedicationEntry(entry: MedicationEntry, record: MedicationRecord?) {
        scope.launch {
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
            targetUid = { session.activeTargetUid },
            personName = { session.activeTargetName ?: profileStore.get().nickname }
        )
        session.reload()
        refreshActiveMedicationEntries()
        refreshAllMedicationEntries()
    }

    fun updateMedicationEntry(edited: MedicationEntry) {
        val targetUid = session.activeTargetUid
        scope.launch {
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
            remoteWrites.uploadMedicationEntry(entry, entry.targetUid ?: targetUid, medications.getMedicationRecord(entry.medicationId))
            session.reload()
            refreshActiveMedicationEntries()
            refreshAllMedicationEntries()
        }
    }

    fun deleteMedicationEntry(entry: MedicationEntry) {
        val targetUid = session.activeTargetUid
        scope.launch {
            medications.deleteMedicationEntry(entry)
            reminderScheduler.cancelReminder(entry)
            remoteWrites.deleteMedicationEntryRemote(entry.remoteId ?: entry.id, entry.targetUid ?: targetUid)
            session.reload()
            refreshActiveMedicationEntries()
            refreshAllMedicationEntries()
        }
    }

    fun deleteMedicationEntryLocal(id: Long) {
        scope.launch {
            val stored = medications.getMedicationEntry(id)
            medications.deleteMedicationEntryById(id)
            if (stored != null) {
                reminderScheduler.cancelReminder(stored)
            } else {
                reminderScheduler.cancelReminder(id, null)
            }
            session.reload()
            refreshActiveMedicationEntries()
            refreshAllMedicationEntries()
        }
    }

    fun insertMedicationRecord(medication: MedicationRecord) {
        val tagged = medication.copy(targetUid = session.activeTargetUid)
        scope.launch {
            val existing = medications.getMedicationByName(tagged.name, tagged.targetUid)
            if (existing != null) {
                val updated = tagged.copy(id = existing.id)
                medications.updateMedication(updated)
                remoteWrites.uploadMedicationRecord(updated, tagged.targetUid)
            } else {
                val newRecord = if (tagged.id == 0L) tagged.copy(id = newRecordId()) else tagged
                remoteWrites.uploadMedicationRecord(medications.insertMedicationWithFreshId(newRecord), tagged.targetUid)
            }
        }
    }

    fun updateMedicationRecord(record: MedicationRecord) {
        val tagged = record.copy(targetUid = session.activeTargetUid)
        scope.launch {
            medications.updateMedication(tagged)
            remoteWrites.uploadMedicationRecord(tagged, tagged.targetUid)
        }
    }

    fun deleteMedicationRecord(record: MedicationRecord) {
        val targetUid = session.activeTargetUid
        scope.launch {
            cancelRemindersReferencing(record)
            medications.deleteMedication(record)
            remoteWrites.deleteMedicationRecordRemote(record.id, record.targetUid ?: targetUid)
            session.reload()
            refreshActiveMedicationEntries()
            refreshAllMedicationEntries()
        }
    }

    private suspend fun cancelRemindersReferencing(record: MedicationRecord) {
        val entries = fallbackOnError(emptyList()) { medications.getActiveMedicationEntries() }
        entries.filter { it.medicationId == record.id }.forEach { entry ->
            reminderScheduler.cancelReminder(entry)
        }
    }

    fun markMedicationTaken(entryId: Long, date: String) {
        val targetUid = session.activeTargetUid
        scope.launch {
            if (date == currentDay.value) updateCurrentDayIfNeeded()
            markTaken(
                entryId,
                date,
                targetUid,
                takenByUid = { profileStore.get().firebaseUid },
                onCourseCompleted = { completed ->
                    reminderScheduler.cancelReminder(completed)
                    session.reload()
                }
            )
            if (date == currentDay.value) refreshTakenToday()
        }
    }

    fun unmarkMedicationTaken(entryId: Long, date: String) {
        val targetUid = session.activeTargetUid
        scope.launch {
            if (date == currentDay.value) updateCurrentDayIfNeeded()
            val existing = medications.getMedicationTakenLogForDate(entryId, date, targetUid)
            if (existing != null) {
                medications.deleteMedicationTakenLog(existing)
                val entry = medications.getMedicationEntry(entryId)
                emitRemoteTakenDeletes(entry?.remoteId ?: entryId, date, existing.id, targetUid)
            }
            if (date == currentDay.value) refreshTakenToday()
        }
    }

    fun deleteAllTakenLogsInRange(entryId: Long, startDate: String, endDate: String) {
        val targetUid = session.activeTargetUid
        scope.launch {
            val entry = medications.getMedicationEntry(entryId)
            val canonicalEntryId = entry?.remoteId ?: entryId
            val logs = medications.getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, targetUid)
            logs.forEach { log ->
                medications.deleteMedicationTakenLog(log)
                emitRemoteTakenDeletes(canonicalEntryId, log.date, log.id, targetUid)
            }
            refreshTakenToday()
        }
    }

    suspend fun loadTakenLogsForEntryInRange(
        entryId:   Long,
        startDate: String,
        endDate:   String
    ): List<MedicationTakenLog> =
        fallbackOnError(emptyList()) {
            medications.getMedicationTakenLogsForEntryInRange(entryId, startDate, endDate, session.activeTargetUid)
        }

    suspend fun loadTakenLogsForDate(date: String): List<MedicationTakenLog> =
        fallbackOnError(emptyList()) {
            medications.getMedicationTakenLogsForDate(date, session.activeTargetUid)
        }

    suspend fun loadTakenLogsInRange(startDate: String, endDate: String): List<MedicationTakenLog> =
        fallbackOnError(emptyList()) {
            medications.getMedicationTakenLogsInRange(startDate, endDate, session.activeTargetUid)
        }

    fun markRemoteEntryTakenToday(remoteEntryId: Long, takenByUid: String?, date: String) {
        if (date == currentDay.value) updateCurrentDayIfNeeded()
        remoteWrites.uploadOwnTakenFact(MarkMedicationTakenUseCase.takenFact(remoteEntryId, date, takenByUid), session.activeTargetUid)
        if (date == currentDay.value) {
            _takenEntryIdsToday.value = _takenEntryIdsToday.value + remoteEntryId
        }
    }

    fun unmarkRemoteEntryTakenToday(remoteEntryId: Long, remoteLogId: Long, date: String) {
        remoteWrites.deleteMedicationTakenLogRemote(remoteLogId, session.activeTargetUid)
        if (date == currentDay.value) {
            _takenEntryIdsToday.value = _takenEntryIdsToday.value - remoteEntryId
        }
    }

    private fun emitRemoteTakenDeletes(canonicalEntryId: Long, date: String, legacyId: Long, targetUid: String?) {
        val factId = medicationTakenFactId(canonicalEntryId, date)
        remoteWrites.deleteMedicationTakenLogRemote(factId, targetUid)
        if (legacyId != factId) remoteWrites.deleteMedicationTakenLogRemote(legacyId, targetUid)
    }

    suspend fun refreshTakenToday() {
        updateCurrentDayIfNeeded()
        val logs = medications.getMedicationTakenLogsForDate(currentDay.value, session.activeTargetUid)
        _takenEntryIdsToday.value = logs.map { it.medicationEntryId }.toSet()
    }

    fun updateCurrentDayIfNeeded(): Boolean {
        val today = todayProvider()
        val previous = _currentDay.value
        if (today == previous) return false
        _takenEntryIdsToday.value = emptySet()
        _currentDay.value = today
        onDayChanged(previous, today)
        return true
    }

    private suspend fun refreshActiveMedicationEntries() {
        _activeMedicationEntries.value = fallbackOnError(emptyList()) {
            if (session.activeTargetUid != null) {
                medications.getActiveMedicationEntriesTarget(session.activeTargetUid!!)
            } else {
                medications.getActiveMedicationEntriesOwn()
            }
        }
        refreshTakenToday()
    }

    private suspend fun refreshAllMedicationEntries() {
        _allMedicationEntries.value = fallbackOnError(emptyList()) {
            if (session.activeTargetUid != null) {
                medications.getAllMedicationEntriesTarget(session.activeTargetUid!!)
            } else {
                medications.getAllMedicationEntriesOwn()
            }
        }
    }

    suspend fun syncMedicationStatuses() {
        withContext(NonCancellable) { syncMedicationStatusesNow() }
        currentCoroutineContext().ensureActive()
    }

    private suspend fun syncMedicationStatusesNow() {
        fallbackOnError(Unit) {
            val newlyCompletedIds = medications.syncMedicationStatuses(currentDay.value)
            newlyCompletedIds.forEach { id ->
                val stored = fallbackOnError(null) { medications.getMedicationEntry(id) }
                if (stored != null) {
                    reminderScheduler.cancelReminder(stored)
                } else {
                    reminderScheduler.cancelReminder(id, null)
                }
            }
        }
    }

    suspend fun refreshMedicationLists() {
        _activeMedicationEntries.value = fallbackOnError(emptyList()) {
            if (session.activeTargetUid != null) medications.getActiveMedicationEntriesTarget(session.activeTargetUid!!) else medications.getActiveMedicationEntriesOwn()
        }

        _allMedicationEntries.value = fallbackOnError(emptyList()) {
            if (session.activeTargetUid != null) medications.getAllMedicationEntriesTarget(session.activeTargetUid!!) else medications.getAllMedicationEntriesOwn()
        }
    }
}
