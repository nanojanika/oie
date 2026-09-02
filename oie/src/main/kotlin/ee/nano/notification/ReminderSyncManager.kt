package ee.nano.notification

import android.content.Context
import android.util.Log
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.data.local.DiaryDao
import ee.nano.sync.SyncService
import ee.nano.util.DateUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    private var date = initialDate
    private var ids = emptySet<ScopedMedicationEntryId>()

    @Synchronized
    fun update(newDate: String, currentIds: Set<ScopedMedicationEntryId>): TakenStateChange {
        val dayChanged = newDate != date
        val change = TakenStateChange(
            newlyMarked = if (dayChanged) currentIds else currentIds - ids,
            newlyUnmarked = if (dayChanged) emptySet() else ids - currentIds,
            dayChanged = dayChanged
        )
        date = newDate
        ids = currentIds
        return change
    }

    @Synchronized
    fun contains(id: ScopedMedicationEntryId): Boolean = id in ids
}

private data class ReminderContext(
    val subjectKind: MedicationSubjectKind,
    val subjectUid: String,
    val reminderTargetUid: String?,
    val entries: List<MedicationEntry>,
    val records: Map<Long, MedicationRecord>,
    val personName: String?
)

internal fun MedicationEntry.isReminderCandidate(): Boolean =
    reminderEnabled && status != MedicationStatus.COMPLETED

class ReminderSyncManager(
    private val context: Context,
    private val syncService: SyncService,
    private val dao: DiaryDao,
    private val scope: CoroutineScope,
    private val todayProvider: () -> String = DateUtils::today,
    private val dayCheckIntervalMillis: Long = 60_000L
) {
    private val tag = "ReminderSyncManager"
    private val currentDay = MutableStateFlow(todayProvider())
    private val takenCache = DateScopedTakenCache(currentDay.value)

    fun start() {
        scope.launch {
            while (true) {
                delay(dayCheckIntervalMillis)
                val today = todayProvider()
                if (today != currentDay.value) {
                    Log.i(tag, "New day detected: $today (was ${currentDay.value}). Resetting reminder window.")
                    takenCache.update(today, emptySet())
                    currentDay.value = today
                    MedicationReminderScheduler.rescheduleAllReminders(context)
                }
            }
        }

        scope.launch {
            combine(
                syncService.remoteOwnMedicationEntries,
                syncService.remoteOwnMedicationRecords,
                syncService.currentUid,
                currentDay
            ) { entries, records, uid, _ ->
                ReminderContext(MedicationSubjectKind.OWN, uid.orEmpty(), null, entries, records.associateBy { it.id }, syncService.getOwnerNickname())
            }.collect { syncReminders(it) }
        }

        scope.launch {
            combine(
                syncService.childrenMedicationEntries,
                syncService.childrenMedicationRecords,
                syncService.linkedChildren,
                currentDay
            ) { entryMap, recordMap, children, _ ->
                val names = children.associate { it.uid to it.nickname }
                entryMap.map { (uid, entries) ->
                    ReminderContext(MedicationSubjectKind.CHILD, uid, uid, entries, recordMap[uid].orEmpty().associateBy { it.id }, names[uid])
                }
            }.collect { contexts -> contexts.forEach(::syncReminders) }
        }

        scope.launch {
            combine(
                syncService.dependentMedicationEntries,
                syncService.dependentMedicationRecords,
                syncService.dependents,
                currentDay
            ) { entryMap, recordMap, dependents, _ ->
                val names = dependents.associate { it.id to it.nickname }
                entryMap.map { (id, entries) ->
                    ReminderContext(MedicationSubjectKind.DEPENDENT, id, id, entries, recordMap[id].orEmpty().associateBy { it.id }, names[id])
                }
            }.collect { contexts -> contexts.forEach(::syncReminders) }
        }

        scope.launch {
            combine(
                syncService.remoteOwnMedicationTakenLogs,
                syncService.childrenMedicationTakenLogs,
                syncService.dependentMedicationTakenLogs,
                syncService.currentUid,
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
                    Log.d(tag, "Medications unmarked via sync: ${change.newlyUnmarked}. Re-scheduling.")
                    change.newlyUnmarked.forEach { key ->
                        resolveReminder(key)?.let { (entry, record, personName) ->
                            if (entry.isReminderDueOn(day)) {
                                MedicationReminderScheduler.scheduleReminder(
                                    context, entry, record?.name.orEmpty(), personName
                                )
                            }
                        }
                    }
                }

                if (change.newlyMarked.isNotEmpty()) {
                    Log.d(tag, "Medications marked via sync: ${change.newlyMarked}. Cancelling today's reminders.")
                    change.newlyMarked.forEach { key ->
                        resolveReminder(key)?.let { (entry, record, personName) ->
                            if (entry.isReminderDueOn(day)) {
                                MedicationReminderScheduler.cancelAndScheduleNext(
                                    context, entry, record?.name.orEmpty(), personName
                                )
                            }
                        }
                    }
                }
            }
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
        val activeRemoteIds = reminderContext.entries
            .filter(MedicationEntry::isReminderCandidate)
            .map { it.remoteId ?: it.id }
            .toSet()

        reminderContext.entries
            .filterNot(MedicationEntry::isReminderCandidate)
            .forEach { entry ->
                val scopedEntry = entry.withReminderTarget(reminderContext.reminderTargetUid)
                MedicationReminderScheduler.cancelReminder(context, scopedEntry.id, scopedEntry.targetUid)
                Log.d(tag, "Cancelled invalid remote reminder for ${reminderContext.personName ?: "self"}: entry ${entry.id} (${entry.status}, reminderEnabled=${entry.reminderEnabled})")
            }

        val enabledReminders = reminderContext.entries
            .filter(MedicationEntry::isReminderCandidate)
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
                autoAdoptReminders(reminderContext, enabledReminders)
            }
        }

        enabledReminders.forEach { entry ->
            val scopedEntry = entry.withReminderTarget(reminderContext.reminderTargetUid)
            MedicationReminderScheduler.scheduleReminder(
                context,
                scopedEntry,
                reminderContext.records[entry.medicationId]?.name.orEmpty(),
                reminderContext.personName
            )
            Log.d(tag, "Synced remote reminder for ${reminderContext.personName ?: "self"} at ${entry.reminderTime}")
        }

        scope.launch(Dispatchers.IO) {
            val targetUid = when (reminderContext.subjectKind) {
                MedicationSubjectKind.OWN -> null
                else -> reminderContext.reminderTargetUid ?: reminderContext.subjectUid
            }
            val localEntries = if (targetUid == null) {
                dao.getActiveMedicationEntriesOwn()
            } else {
                dao.getActiveMedicationEntriesTarget(targetUid)
            }
            val staleLocalEntries = localEntries.filter { localEntry ->
                localEntry.reminderEnabled &&
                    localEntry.status != MedicationStatus.COMPLETED &&
                    localEntry.remoteId != null &&
                    (localEntry.remoteId ?: localEntry.id) !in activeRemoteIds
            }
            staleLocalEntries.forEach { staleEntry ->
                MedicationReminderScheduler.cancelReminder(context, staleEntry.id, staleEntry.targetUid)
                Log.d(tag, "Cancelled stale remote reminder for ${reminderContext.personName ?: "self"}: entry ${staleEntry.id} remoteId=${staleEntry.remoteId}")
            }
        }
    }

    private suspend fun autoAdoptReminders(
        context: ReminderContext,
        reminders: List<MedicationEntry>
    ) = withContext(Dispatchers.IO) {
        reminders.forEach { remoteEntry ->
            try {
                context.records[remoteEntry.medicationId]?.let { record ->
                    val existingRecord = dao.getMedicationRecord(record.id)
                    if (existingRecord == null) {
                        dao.insertMedication(record)
                    }
                }

                val roomTargetUid = if (context.subjectKind == MedicationSubjectKind.OWN) null else context.subjectUid

                val existing = dao.getMedicationEntryByFlexibleId(
                    remoteEntry.remoteId ?: remoteEntry.id,
                    roomTargetUid
                )

                val entryToSave = remoteEntry.copy(
                    id = existing?.id ?: 0L,
                    remoteId = remoteEntry.remoteId ?: remoteEntry.id,
                    targetUid = roomTargetUid
                )

                if (existing == null) {
                    dao.insertMedicationEntry(entryToSave)
                    Log.d(tag, "Auto-adopted new remote reminder for ${context.personName ?: "self"}")
                } else if (existing != entryToSave) {
                    dao.updateMedicationEntry(entryToSave)
                    Log.d(tag, "Updated auto-adopted reminder for ${context.personName ?: "self"}")
                }
            } catch (e: Exception) {
                Log.w(tag, "Auto-adoption failed for entry ${remoteEntry.id}: ${e.message}")
            }
        }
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
        
        val localEntry = dao.getMedicationEntryByRemoteId(key.canonicalEntryId)
            ?.takeIf { it.targetUid == key.subjectUid || key.subjectUid == syncService.currentUid.value }
        val entry = (localEntry ?: remoteEntry).withReminderTarget(reminderContext.reminderTargetUid)
        return Triple(entry, reminderContext.records[remoteEntry.medicationId], reminderContext.personName)
    }

    private fun allReminderContexts(): List<ReminderContext> {
        val ownUid = syncService.currentUid.value.orEmpty()
        val own = ReminderContext(
            MedicationSubjectKind.OWN,
            ownUid,
            null,
            syncService.remoteOwnMedicationEntries.value,
            syncService.remoteOwnMedicationRecords.value.associateBy { it.id },
            syncService.getOwnerNickname()
        )
        val childNames = syncService.linkedChildren.value.associate { it.uid to it.nickname }
        val children = syncService.childrenMedicationEntries.value.map { (uid, entries) ->
            ReminderContext(
                MedicationSubjectKind.CHILD,
                uid,
                uid,
                entries,
                syncService.childrenMedicationRecords.value[uid].orEmpty().associateBy { it.id },
                childNames[uid]
            )
        }
        val dependentNames = syncService.dependents.value.associate { it.id to it.nickname }
        val dependents = syncService.dependentMedicationEntries.value.map { (id, entries) ->
            ReminderContext(
                MedicationSubjectKind.DEPENDENT,
                id,
                id,
                entries,
                syncService.dependentMedicationRecords.value[id].orEmpty().associateBy { it.id },
                dependentNames[id]
            )
        }
        return listOf(own) + children + dependents
    }
}

private fun MedicationEntry.isReminderDueOn(date: String): Boolean =
    reminderEnabled && status != MedicationStatus.COMPLETED && isActiveOnDate(date)

internal fun MedicationEntry.withReminderTarget(targetUid: String?): MedicationEntry =
    targetUid?.let { copy(targetUid = it) } ?: this
