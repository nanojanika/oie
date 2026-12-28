package ee.nano.notification

import ee.nano.domain.enum.MedicationStatus.COMPLETED
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.SyncState.PENDING
import ee.nano.domain.model.SyncState.SYNCED
import ee.nano.domain.model.statusOn
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.SyncAuthState
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import ee.nano.domain.sync.OwnCollection
import ee.nano.util.AppLog
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

internal enum class MedicationSubjectKind { OWN, CHILD, DEPENDENT }

internal data class ScopedMedicationEntryId(
    val subjectKind: MedicationSubjectKind,
    val subjectUid: String,
    val canonicalEntryId: Long
)

internal data class TakenStateChange(
    val newlyMarked: Set<ScopedMedicationEntryId>,
    val newlyUnmarked: Set<ScopedMedicationEntryId>,
    val dayChanged: Boolean
)

internal class DateScopedTakenCache(initialDate: String) {
    private val lock = SynchronizedObject()
    private var date = initialDate
    private var ids = emptySet<ScopedMedicationEntryId>()

    fun update(newDate: String, currentIds: Set<ScopedMedicationEntryId>): TakenStateChange = synchronized(lock) {
        val dayChanged = newDate != date
        val change = TakenStateChange(
            newlyMarked = if (dayChanged) currentIds else currentIds - ids,
            newlyUnmarked = if (dayChanged) emptySet() else ids - currentIds,
            dayChanged = dayChanged
        )
        date = newDate
        ids = currentIds
        change
    }

    fun contains(id: ScopedMedicationEntryId): Boolean = synchronized(lock) { id in ids }
}

interface ReminderSyncInstallState {
    fun isFirstStartForReminders(): Boolean
    fun exactAlarmGrantWasRevoked(): Boolean
    fun markReminderReplanDone()
}

private data class ReminderContext(
    val subjectKind: MedicationSubjectKind,
    val subjectUid: String,
    val reminderTargetUid: String?,
    val entries: List<MedicationEntry>,
    val records: Map<Long, MedicationRecord>,
    val personName: String?
)

internal fun MedicationEntry.isReminderCandidate(today: String): Boolean =
    reminderEnabled && statusOn(today) != COMPLETED

class ReminderSyncManager(
    private val installState: ReminderSyncInstallState,
    private val syncAuth: SyncAuthState,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val ownerNickname: () -> String?,
    private val medications: IMedicationRepository,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val reminders: IMedicationReminderScheduler,
    private val ownCollections: StateFlow<Map<String, OwnCollection>> = MutableStateFlow(emptyMap()),
    private val ownRoomLock: Mutex = Mutex(),
    private val personCourses: StateFlow<Map<String, OwnCollection>> = MutableStateFlow(emptyMap()),
    private val onReplan: () -> Unit = {},
    private val deletedByAccountDeletion: (person: String, courseId: Long) -> Boolean = { _, _ -> false },
    private val todayProvider: () -> String,
    private val dayCheckInterval: Duration = 1.minutes
) {
    private val tag = "ReminderSyncManager"
    private val currentDay = MutableStateFlow(todayProvider())
    private val takenCache = DateScopedTakenCache(currentDay.value)
    private val lastSynced = mutableMapOf<Pair<MedicationSubjectKind, String>, Any>()
    private val lastSyncedLock = SynchronizedObject()

    private suspend fun replanRoomRemindersIfNeeded(revoked: Boolean) {
        try {
            val firstOnThisInstall = installState.isFirstStartForReminders()
            if (!revoked && !firstOnThisInstall) return
            AppLog.i(tag) { if (revoked) "Exact alarms were revoked; replanning the Room reminders" else "First start on this install; planning the Room reminders" }
            if (reminders.replanAllReminders()) installState.markReminderReplanDone()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(tag, "Replanning the Room reminders failed", e)
        }
    }

    fun start() {
        val revoked = installState.exactAlarmGrantWasRevoked()
        scope.launch(ioDispatcher) { replanRoomRemindersIfNeeded(revoked) }
        scope.launch {
            while (true) {
                delay(dayCheckInterval)
                val today = todayProvider()
                if (today != currentDay.value) {
                    AppLog.i(tag) { "New day detected: $today (was ${currentDay.value}). Resetting reminder window." }
                    takenCache.update(today, emptySet())
                    currentDay.value = today
                    reminders.rescheduleAllReminders()
                    onReplan()
                }
            }
        }

        scope.launch {
            combine(
                ownRemoteData.remoteOwnMedicationEntries,
                ownRemoteData.remoteOwnMedicationRecords,
                syncAuth.currentUid,
                ownCollections,
                currentDay
            ) { entries, records, uid, _, _ ->
                ReminderContext(MedicationSubjectKind.OWN, uid.orEmpty(), null, entries, records.associateBy { it.id }, ownerNickname())
            }.collect { syncReminders(it) }
        }

        scope.launch {
            combine(
                linkedChildrenData.childrenMedicationEntries,
                linkedChildrenData.childrenMedicationRecords,
                linkedChildrenData.linkedChildren,
                personCourses,
                currentDay
            ) { entryMap, recordMap, children, _, _ ->
                val names = children.associate { it.uid to it.nickname }
                entryMap.map { (uid, entries) ->
                    ReminderContext(MedicationSubjectKind.CHILD, uid, uid, entries, recordMap[uid].orEmpty().associateBy { it.id }, names[uid])
                }
            }.collect { contexts -> syncChanged(MedicationSubjectKind.CHILD, contexts) }
        }

        scope.launch {
            combine(
                dependentsData.dependentMedicationEntries,
                dependentsData.dependentMedicationRecords,
                dependentsData.dependents,
                personCourses,
                currentDay
            ) { entryMap, recordMap, dependents, _, _ ->
                val names = dependents.associate { it.id to it.nickname }
                entryMap.map { (id, entries) ->
                    ReminderContext(MedicationSubjectKind.DEPENDENT, id, id, entries, recordMap[id].orEmpty().associateBy { it.id }, names[id])
                }
            }.collect { contexts -> syncChanged(MedicationSubjectKind.DEPENDENT, contexts) }
        }

        scope.launch {
            combine(
                ownRemoteData.remoteOwnMedicationTakenLogs,
                linkedChildrenData.childrenMedicationTakenLogs,
                dependentsData.dependentMedicationTakenLogs,
                syncAuth.currentUid,
                currentDay
            ) { ownLogs, childLogs, dependentLogs, ownUid, day ->
                buildSet {
                    addTakenIds(MedicationSubjectKind.OWN, ownUid.orEmpty(), ownLogs, day)
                    childLogs.forEach { (uid, logs) -> addTakenIds(MedicationSubjectKind.CHILD, uid, logs, day) }
                    dependentLogs.forEach { (id, logs) -> addTakenIds(MedicationSubjectKind.DEPENDENT, id, logs, day) }
                } to day
            }.collect { (currentIds, day) ->
                val change = takenCache.update(day, currentIds)
                if (change.newlyUnmarked.isNotEmpty()) {
                    AppLog.d(tag) { "Medications unmarked via sync: ${change.newlyUnmarked}. Re-scheduling." }
                    change.newlyUnmarked.forEach { key ->
                        resolveReminder(key)?.let { (entry, record, personName) ->
                            if (entry.isReminderDueOn(day)) {
                                reminders.scheduleReminder(
                                    entry,
                                    record?.name.orEmpty(),
                                    personName,
                                    isCustom = record?.isCustom == true
                                )
                            }
                        }
                    }
                }

                if (change.newlyMarked.isNotEmpty()) {
                    AppLog.d(tag) { "Medications marked via sync: ${change.newlyMarked}. Cancelling today's reminders." }
                    change.newlyMarked.forEach { key ->
                        resolveReminder(key)?.let { (entry, record, personName) ->
                            if (entry.isReminderDueOn(day)) {
                                reminders.cancelAndScheduleNext(
                                    entry,
                                    record?.name.orEmpty(),
                                    personName,
                                    isCustom = record?.isCustom == true
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun resyncAll() {
        scope.launch {
            try {
                allReminderContexts().forEach(::syncReminders)
                onReplan()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(tag, "Replanning synced reminders failed", e)
            }
        }
    }

    private fun syncChanged(kind: MedicationSubjectKind, contexts: List<ReminderContext>) {
        val listed = contexts.mapTo(HashSet()) { it.subjectUid }
        synchronized(lastSyncedLock) { lastSynced.keys.removeAll { it.first == kind && it.second !in listed } }
        contexts.forEach { context ->
            val state = Triple(context, personCourses.value[context.subjectUid], currentDay.value)
            val changed = synchronized(lastSyncedLock) { lastSynced.put(kind to context.subjectUid, state) != state }
            if (changed) syncReminders(context)
        }
    }

    private fun MutableSet<ScopedMedicationEntryId>.addTakenIds(
        subjectKind: MedicationSubjectKind,
        subjectUid: String,
        logs: List<MedicationTakenLog>,
        day: String
    ) {
        logs.asSequence()
            .filter { it.date == day }
            .mapTo(this) { ScopedMedicationEntryId(subjectKind, subjectUid, it.medicationEntryId) }
    }

    private fun syncReminders(reminderContext: ReminderContext) {
        val today = currentDay.value
        val activeRemoteIds = reminderContext.entries
            .filter { it.isReminderCandidate(today) }
            .map { it.remoteId ?: it.id }
            .toSet()

        reminderContext.entries
            .filterNot { it.isReminderCandidate(today) }
            .forEach { entry ->
                val scopedEntry = entry.withReminderTarget(reminderContext.reminderTargetUid)
                reminders.cancelReminder(scopedEntry)
                AppLog.d(tag) {
                    "Cancelled invalid remote reminder for ${reminderContext.personName ?: "self"}: entry ${entry.id} " +
                        "(${entry.statusOn(today)}, reminderEnabled=${entry.reminderEnabled})"
                }
            }

        val enabledReminders = reminderContext.entries
            .filter { it.isReminderCandidate(today) }
            .filterNot {
                takenCache.contains(
                    ScopedMedicationEntryId(
                        reminderContext.subjectKind,
                        reminderContext.subjectUid,
                        it.remoteId ?: it.id
                    )
                )
            }

        if (enabledReminders.isNotEmpty()) {
            scope.launch {
                ownRoomLock.withLock {
                    val latest = if (reminderContext.subjectKind == MedicationSubjectKind.OWN) ownCollections.value[OWN_COURSES]
                    else personCourses.value[reminderContext.subjectUid]
                    val listed = enabledReminders.listedIn(latest)
                    val adopted = autoAdoptReminders(reminderContext, listed)
                    listed.forEach { remote -> scheduleSynced(reminderContext, remote, adopted[remote], today) }
                }
            }
        }

        val isOwn = reminderContext.subjectKind == MedicationSubjectKind.OWN
        if (isOwn && reminderContext.subjectUid.isEmpty()) return

        scope.launch(ioDispatcher) {
            ownRoomLock.withLock {
                val targetUid = when (reminderContext.subjectKind) {
                    MedicationSubjectKind.OWN -> null
                    else -> reminderContext.reminderTargetUid ?: reminderContext.subjectUid
                }
                val localEntries = if (targetUid == null) {
                    medications.getActiveMedicationEntriesOwn(today)
                } else {
                    medications.getActiveMedicationEntriesTarget(targetUid, today)
                }
                val staleLocalEntries = localEntries.filter { localEntry ->
                    localEntry.syncState == SYNCED &&
                        localEntry.reminderEnabled &&
                        localEntry.statusOn(today) != COMPLETED &&
                        localEntry.remoteId != null &&
                        localEntry.remoteId !in activeRemoteIds
                }
                val courses = if (targetUid == null) ownCollections.value[OWN_COURSES] else personCourses.value[targetUid]
                if (courses?.fromServer == false || (courses == null && targetUid == null)) return@withLock
                val person = targetUid ?: reminderContext.subjectUid
                staleLocalEntries
                    .filter { courses == null || it.remoteId !in courses.ids }
                    .filterNot { deletedByAccountDeletion(person, requireNotNull(it.remoteId)) }
                    .forEach { staleEntry ->
                        reminders.cancelReminder(staleEntry)
                        AppLog.d(tag) { "Cancelled stale remote reminder for ${reminderContext.personName ?: "self"}: entry ${staleEntry.id} remoteId=${staleEntry.remoteId}" }
                    }
            }
        }
    }

    private fun scheduleSynced(reminderContext: ReminderContext, remote: MedicationEntry, adopted: MedicationEntry?, today: String) {
        val roomWins = adopted != null && (adopted.syncState == PENDING || adopted.updatedAt > remote.updatedAt)
        val entry = (if (roomWins) requireNotNull(adopted) else remote).withReminderTarget(reminderContext.reminderTargetUid)
        if (!entry.isReminderCandidate(today)) {
            reminders.cancelReminder(entry)
            return
        }
        val record = reminderContext.records[remote.medicationId]
        reminders.scheduleReminder(entry, record?.name.orEmpty(), reminderContext.personName, isCustom = record?.isCustom == true)
        AppLog.d(tag) { "Synced remote reminder for ${reminderContext.personName ?: "self"} at ${entry.reminderTime}" }
    }

    private suspend fun autoAdoptReminders(
        context: ReminderContext,
        reminders: List<MedicationEntry>
    ): Map<MedicationEntry, MedicationEntry> {
        val stored = HashMap<MedicationEntry, MedicationEntry>()
        reminders.forEach { remoteEntry ->
            try {
                val roomTargetUid = if (context.subjectKind == MedicationSubjectKind.OWN) null else context.subjectUid
                val adopted = medications.adoptMedicationEntry(remoteEntry, context.records[remoteEntry.medicationId], roomTargetUid)
                adopted?.let { stored[remoteEntry] = it.entry }
                when {
                    adopted == null -> AppLog.w(tag, "Auto-adoption skipped: unknown medication") { "entry ${remoteEntry.id}, medication ${remoteEntry.medicationId}" }
                    adopted.inserted -> AppLog.d(tag) { "Auto-adopted new remote reminder for ${context.personName ?: "self"}" }
                    else -> AppLog.d(tag) { "Checked auto-adopted reminder for ${context.personName ?: "self"}" }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(tag, "Auto-adoption failed", e) { "entry ${remoteEntry.id}" }
            }
        }
        return stored
    }

    private suspend fun resolveReminder(
        key: ScopedMedicationEntryId
    ): Triple<MedicationEntry, MedicationRecord?, String?>? {
        val reminderContext = allReminderContexts().firstOrNull {
            it.subjectKind == key.subjectKind && it.subjectUid == key.subjectUid
        }
            ?: return null
        val remoteEntry = reminderContext.entries.firstOrNull { (it.remoteId ?: it.id) == key.canonicalEntryId }
            ?: return null

        val record = reminderContext.records[remoteEntry.medicationId]
        val localEntry = medications.localReminderCourse(key, remoteEntry, record)
        val entry = (localEntry ?: remoteEntry).withReminderTarget(reminderContext.reminderTargetUid)
        return Triple(entry, record, reminderContext.personName)
    }

    private fun allReminderContexts(): List<ReminderContext> {
        val ownUid = syncAuth.currentUid.value.orEmpty()
        val own = ReminderContext(
            MedicationSubjectKind.OWN,
            ownUid,
            null,
            ownRemoteData.remoteOwnMedicationEntries.value,
            ownRemoteData.remoteOwnMedicationRecords.value.associateBy { it.id },
            ownerNickname()
        )
        val childNames = linkedChildrenData.linkedChildren.value.associate { it.uid to it.nickname }
        val children = linkedChildrenData.childrenMedicationEntries.value.map { (uid, entries) ->
            ReminderContext(
                MedicationSubjectKind.CHILD,
                uid,
                uid,
                entries,
                linkedChildrenData.childrenMedicationRecords.value[uid].orEmpty().associateBy { it.id },
                childNames[uid]
            )
        }
        val dependentNames = dependentsData.dependents.value.associate { it.id to it.nickname }
        val dependents = dependentsData.dependentMedicationEntries.value.map { (id, entries) ->
            ReminderContext(
                MedicationSubjectKind.DEPENDENT,
                id,
                id,
                entries,
                dependentsData.dependentMedicationRecords.value[id].orEmpty().associateBy { it.id },
                dependentNames[id]
            )
        }
        return listOf(own) + children + dependents
    }
}

internal suspend fun IMedicationRepository.localReminderCourse(
    key: ScopedMedicationEntryId,
    remoteEntry: MedicationEntry,
    record: MedicationRecord? = null
): MedicationEntry? {
    val roomTargetUid = if (key.subjectKind == MedicationSubjectKind.OWN) null else key.subjectUid
    getMedicationEntryByRemoteIdAndTarget(key.canonicalEntryId, roomTargetUid)?.let { return it }
    val synced = record ?: getMedicationRecord(remoteEntry.medicationId)
    return findCourseByMatch(
        ReminderCourseRef(
            key.canonicalEntryId,
            key.canonicalEntryId,
            remoteEntry.medicationId,
            remoteEntry.startDate,
            medicationName = synced?.name.orEmpty(),
            isCustom = synced?.isCustom == true
        ),
        roomTargetUid
    )
}

private const val OWN_COURSES = "medicationEntries"

private fun List<MedicationEntry>.listedIn(list: OwnCollection?): List<MedicationEntry> =
    list?.takeIf { it.fromServer }?.let { server -> filter { (it.remoteId ?: it.id) in server.ids } } ?: this

private fun MedicationEntry.isReminderDueOn(date: String): Boolean =
    reminderEnabled && statusOn(date) != COMPLETED && isActiveOnDate(date)

internal fun MedicationEntry.withReminderTarget(targetUid: String?): MedicationEntry =
    targetUid?.let { copy(targetUid = it) } ?: this
