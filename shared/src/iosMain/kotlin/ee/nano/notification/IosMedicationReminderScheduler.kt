package ee.nano.notification

import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.KeyValueStore
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.domain.repository.IDiaryDatabaseOpener
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.sync.AccountDeletionGuard
import ee.nano.util.AppLanguage
import ee.nano.util.AppLog
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import platform.Foundation.timeIntervalSince1970

internal const val IOS_REMINDER_PLAN_PREFS = "medication_reminder_ios_plan"

@Serializable
internal data class PlannedCourse(
    val payload: ReminderPayload,
    val next: Long? = null,
    val handed: List<Long> = emptyList(),
    val snooze: ReminderPayload? = null
)

internal class IosReminderSources(
    val medications: IMedicationRepository,
    val personCache: IPersonCacheRepository,
    val profile: IUserProfileRepository,
    val deletionGuard: AccountDeletionGuard = AccountDeletionGuard()
)

internal class IosReminderStores(
    val fireLog: KeyValueStore,
    val planStore: KeyValueStore
)

internal class IosMedicationReminderScheduler(
    sources: IosReminderSources,
    private val opener: IDiaryDatabaseOpener,
    private val database: () -> DiaryDatabase,
    private val clock: IClock,
    private val scope: CoroutineScope,
    stores: IosReminderStores
) : IMedicationReminderScheduler {

    private val medications: IMedicationRepository = sources.medications
    private val personCache: IPersonCacheRepository = sources.personCache
    private val profile: IUserProfileRepository = sources.profile
    private val deletionGuard: AccountDeletionGuard = sources.deletionGuard
    private val fireLog: KeyValueStore = stores.fireLog
    private val planStore: KeyValueStore = stores.planStore

    private val replanLock = Mutex()

    private val refillLock = Mutex()
    private val refillRequests = Channel<Unit>(Channel.CONFLATED)

    private val lock = SynchronizedObject()
    private val courses: MutableMap<String, PlannedCourse> = loadPlan()
    private val versions = mutableMapOf<String, Long>()
    private var versionCounter = 0L

    init {
        scope.launch {
            while (true) {
                refillRequests.receive()
                try {
                    refillNow()
                } catch (e: CancellationException) {
                    ensureActive()
                    AppLog.w(TAG, "Reminder refill failed", e)
                } catch (e: Exception) {
                    AppLog.w(TAG, "Reminder refill failed", e)
                }
            }
        }
        scope.launch {
            var wasRunning = false
            deletionGuard.running.collect { running ->
                if (running) withdrawPendingForDeletion() else if (wasRunning) requestRefill()
                wasRunning = running
            }
        }
    }

    private suspend fun withdrawPendingForDeletion() {
        try {
            refillLock.withLock {
                val now = nowMillis()
                synchronized(lock) {
                    courses.toMap().forEach { (key, course) ->
                        val delivered = course.handed.filter { it <= now }
                        if (delivered.size != course.handed.size) putLocked(key, course.copy(handed = delivered))
                    }
                }
                IosNotificationCenter.removePending(
                    IosNotificationCenter.pendingRequests().map { it.identifier }.filter { ReminderRolling.isReminderRequest(it) }
                )
            }
            AppLog.i(TAG) { "Pending reminders withdrawn: the account is being deleted" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Withdrawing the pending reminders for an account deletion failed", e)
        }
    }

    private fun nowMillis(): Long = clock.nowInstant().toEpochMilliseconds()

    override fun scheduleReminder(entry: MedicationEntry, medicationName: String, personName: String?, isCustom: Boolean) {
        if (!entry.reminderEnabled) {
            cancelAlarm(entry)
            cancelSnooze(entry)
            requestRefill()
            return
        }
        val alarmId = alarmEntryId(entry)
        recordDelivered(entry.targetUid, alarmId)
        val now = nowMillis()
        val trigger = ReminderPlanning.initialValidOccurrence(entry, now, ReminderFireLog.lastFired(fireLog, entry.targetUid, alarmId))
        if (trigger == null) {
            cancelAlarm(entry)
            requestRefill()
            return
        }
        if (ReminderPlanning.tallinnDate(trigger) == ReminderPlanning.tallinnDate(now) && !deletionGuard.running.value) cancelSnooze(entry)
        setAlarm(entry, medicationName, trigger, personName, isCustom)
        requestRefill()
    }

    fun scheduleNextReminder(
        entry: MedicationEntry,
        medicationName: String,
        prevTriggerMillis: Long = nowMillis(),
        personName: String? = null,
        isCustom: Boolean
    ) {
        if (!entry.reminderEnabled) return
        val nextTrigger = ReminderPlanning.nextValidOccurrenceAfterTrigger(entry, prevTriggerMillis, nowMillis()) ?: return
        setAlarm(entry, medicationName, nextTrigger, personName, isCustom)
        requestRefill()
    }

    private fun setAlarm(entry: MedicationEntry, medicationName: String, triggerAtMillis: Long, personName: String?, isCustom: Boolean) {
        val alarmId = alarmEntryId(entry)
        if (alarmId != entry.id) cancelAlarmById(entry.id, entry.targetUid)

        if (ReminderPlanning.isPastCourseEnd(entry, triggerAtMillis)) {
            AppLog.d(TAG) { "Not scheduling reminder for entry ${entry.id}: past end date ${entry.endDate}" }
            cancelAlarmById(alarmId, entry.targetUid)
            return
        }
        if (deletionGuard.running.value) {
            AppLog.i(TAG) { "Not arming entry ${entry.id}: the account is being deleted" }
            return
        }
        val payload = ReminderPayload.forAlarm(entry, medicationName, personName, isCustom, triggerAtMillis)
        edit(courseKey(entry.targetUid, alarmId)) { old -> (old ?: PlannedCourse(payload)).copy(payload = payload, next = triggerAtMillis) }
        AppLog.d(TAG) { "Scheduled reminder for entry ${entry.id} at $triggerAtMillis" }
    }

    override fun cancelReminder(entryId: Long, targetUid: String?) {
        recordDelivered(targetUid, entryId)
        edit(courseKey(targetUid, entryId)) { null }
        removeCourseNotifications(entryId, targetUid)
        requestRefill()
        AppLog.d(TAG) { "Cancelled reminder and dismissed notification for entry $entryId" }
    }

    override fun cancelReminder(entry: MedicationEntry) {
        val alarmId = alarmEntryId(entry)
        cancelReminder(alarmId, entry.targetUid)
        if (alarmId != entry.id) cancelReminder(entry.id, entry.targetUid)
    }

    override fun cancelDeletedReminder(entryId: Long, targetUid: String?) {
        cancelReminder(entryId, targetUid)
        ReminderFireLog.forget(fireLog, targetUid, entryId)
    }

    override fun cancelDeletedReminder(entry: MedicationEntry) {
        val alarmId = alarmEntryId(entry)
        cancelDeletedReminder(alarmId, entry.targetUid)
        if (alarmId != entry.id) cancelDeletedReminder(entry.id, entry.targetUid)
    }

    override fun cancelRemovedPersonReminders(targetUid: String, entryIds: Set<Long>) {
        entryIds.forEach { cancelReminder(it, targetUid) }
        ReminderFireLog.forgetPerson(fireLog, targetUid)
    }

    override fun forgetAllReminders() = ReminderFireLog.clear(fireLog)

    override suspend fun removePersonWithReminders(targetUid: String, removeRows: suspend () -> Unit): Unit = replanLock.withLock {
        val ids = medications.getAllMedicationEntriesTarget(targetUid).flatMapTo(mutableSetOf()) { listOfNotNull(it.id, it.remoteId) }
        cancelRemovedPersonReminders(targetUid, ids)
        removeRows()
    }

    private fun cancelSnooze(entry: MedicationEntry) {
        val alarmId = alarmEntryId(entry)
        cancelSnoozeReminder(alarmId, entry.targetUid)
        if (alarmId != entry.id) cancelSnoozeReminder(entry.id, entry.targetUid)
    }

    private fun cancelAlarm(entry: MedicationEntry) {
        val alarmId = alarmEntryId(entry)
        cancelAlarmById(alarmId, entry.targetUid)
        if (alarmId != entry.id) cancelAlarmById(entry.id, entry.targetUid)
    }

    private fun cancelAlarmById(entryId: Long, targetUid: String?) {
        recordDelivered(targetUid, entryId)
        edit(courseKey(targetUid, entryId)) { it?.copy(next = null)?.takeIf { course -> course.snooze != null } }
    }

    fun cancelSnoozeReminder(entryId: Long, targetUid: String?) {
        edit(courseKey(targetUid, entryId)) { it?.copy(snooze = null)?.takeIf { course -> course.next != null } }
        IosNotificationCenter.removePending(listOf(snoozeRequestId(entryId, targetUid)))
    }

    internal fun snoozeReminder(shown: ReminderPayload): Boolean {
        val now = nowMillis()
        val doseDay = shown.doseDay ?: ReminderPlanning.tallinnDate(now)
        val trigger = ReminderPlanning.snoozeTrigger(now, doseDay, shown.snoozeCount)
        if (trigger == null || deletionGuard.running.value) {
            if (trigger == null) {
                AppLog.d(TAG) { "Not snoozing entry ${shown.entryId}: snooze ${shown.snoozeCount} of ${ReminderPlanning.MAX_SNOOZES} on $doseDay" }
            } else {
                AppLog.i(TAG) { "Not arming entry ${shown.entryId}: the account is being deleted" }
            }
            return false
        }
        val snooze = shown.copy(isSnooze = true, triggerMillis = trigger, doseDay = doseDay, snoozeCount = shown.snoozeCount + 1)
        edit(courseKey(shown.targetUid, shown.entryId)) { old ->
            (old ?: PlannedCourse(shown.copy(isSnooze = false, doseDay = null, snoozeCount = 0))).copy(snooze = snooze)
        }
        AppLog.d(TAG) {
            "Snoozed reminder for entry ${shown.entryId} for ${ReminderPlanning.SNOOZE_MINUTES} mins " +
                "(${snooze.snoozeCount} of ${ReminderPlanning.MAX_SNOOZES})"
        }
        return true
    }

    internal suspend fun snoozeAndApply(shown: ReminderPayload) {
        if (snoozeReminder(shown)) refillNow()
    }

    override fun cancelAndScheduleNext(entry: MedicationEntry, medicationName: String, personName: String?, isCustom: Boolean) {
        cancelReminder(entry)

        val reminderTime = MedicationReminderTime.parseOrNull(
            MedicationReminderTime.normalize(entry.reminderTime)
        ) ?: DEFAULT_REMINDER_TIME

        val todayTrigger = kotlinx.datetime.LocalDateTime(
            clock.nowInstant().toLocalDateTime(DateUtils.APP_ZONE).date,
            reminderTime,
        ).toInstant(DateUtils.APP_ZONE).toEpochMilliseconds()

        scheduleNextReminder(entry, medicationName, todayTrigger, personName, isCustom)
    }

    override fun rescheduleAllReminders() {
        scope.launch {
            try {
                rescheduleAllRemindersGated()
            } catch (e: CancellationException) {
                ensureActive()
                AppLog.w(TAG, "rescheduleAllReminders failed", e)
            } catch (e: Exception) {
                AppLog.w(TAG, "rescheduleAllReminders failed", e)
            }
        }
    }

    internal suspend fun rescheduleAllRemindersGated(): Boolean {
        val deletions = deletionGuard.since()
        if (!deletions.isClear() || opener.open() != null) return false
        rescheduleAllRemindersAndAwait()
        return deletions.isClear()
    }

    override suspend fun replanAllReminders(): Boolean = rescheduleAllRemindersGated()

    suspend fun rescheduleAllRemindersAndAwait() {
        replanLock.withLock {
            val deletions = deletionGuard.since()
            val entries = medications.getActiveMedicationEntries(DateUtils.today(clock))
            val records = medications.getAllMedicationsUnfilteredOnce().associateBy { it.id }
            val enabledEntries = entries.filter { it.reminderEnabled && !heldAfterRemoval(personCache, it.targetUid, TAG) }

            AppLog.d(TAG) { "Boot/Update: found ${entries.size} entries total, ${enabledEntries.size} with reminders" }

            for (entry in enabledEntries) {
                if (!deletions.isClear()) return
                if (heldAfterRemoval(personCache, entry.targetUid, TAG)) continue
                val record = records[entry.medicationId]
                val personName = personCache.getPersonName(entry.targetUid)
                scheduleReminder(entry, record?.name ?: "", personName, isCustom = record?.isCustom == true)
            }
            AppLog.i(TAG) { "Re-scheduled ${enabledEntries.size} reminders after Room lookup" }
        }
        refillNow()
    }

    fun requestRefill() {
        refillRequests.trySend(Unit)
    }

    fun watchRoomChanges() {
        scope.launch {
            try {
                database().invalidationTracker
                    .createFlow(TAKEN_LOG_TABLE, COURSES_TABLE, emitInitialState = false)
                    .collect { requestRefill() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Watching the taken logs failed; the window refills on the other triggers", e)
            }
        }
    }

    fun hasPlannedReminders(): Boolean = synchronized(lock) { courses.values.any { it.next != null || it.snooze != null } }

    suspend fun refillNow(): Unit = refillLock.withLock { refill() }

    private class CourseOutcome(
        val version: Long,
        val course: PlannedCourse,
        val settled: SettledCourse,
        val snooze: ReminderPayload?,
        val candidates: List<WindowCandidate<ReminderPayload>>
    )

    private suspend fun refill() {
        val deletions = deletionGuard.since()
        if (droppedForAccountDeletion(deletions, TAG, "Reminder refill")) return
        val now = nowMillis()
        val today = ReminderPlanning.tallinnDate(now)
        val snapshot = synchronized(lock) { courses.mapValues { (key, course) -> (versions[key] ?: 0L) to course } }
            .filterValues { (_, course) -> !heldAfterRemoval(personCache, course.payload.targetUid, TAG) }
        val databaseOpen = isDatabaseOpen()

        val outcomes = mutableMapOf<String, CourseOutcome>()
        for ((key, versioned) in snapshot) {
            val (version, course) = versioned
            outcomes[key] = refillCourse(version, course, now, today, databaseOpen)
        }
        if (droppedForAccountDeletion(deletions, TAG, "Reminder refill")) return
        outcomes.values.forEach { outcome ->
            outcome.settled.lastFired?.let { recordFired(outcome.course.payload.targetUid, outcome.course.payload.entryId, it) }
        }
        val candidates = outcomes.values.flatMap { it.candidates }

        val window = ReminderRolling.selectWindow(candidates)
        applyWindow(window, now)
        commitOutcomes(outcomes, window)
        collapseDelivered()
        AppLog.d(TAG) { "Reminder window: ${window.size} of ${candidates.size} showings across ${outcomes.size} courses" }
    }

    private suspend fun isDatabaseOpen(): Boolean = try {
        opener.open() == null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.w(TAG, "Diary database unavailable; delivering the reminder payloads", e)
        false
    }

    private suspend fun refillCourse(version: Long, course: PlannedCourse, now: Long, today: String, databaseOpen: Boolean): CourseOutcome {
        val payload = course.payload
        val validator = CourseValidator(payload, databaseOpen)
        val scheduling = validator.localEntry()?.copy(id = payload.entryId, targetUid = payload.targetUid, remoteId = payload.remoteId)
            ?: payload.toMedicationEntry(today)
        val advance = { previous: Long ->
            ReminderPlanning.nextValidOccurrenceAfterTrigger(scheduling, previous, now)
                ?.takeUnless { ReminderPlanning.isPastCourseEnd(scheduling, it) }
        }
        val settled = ReminderRolling.settle(course.next, course.handed.toSet(), now, advance) { trigger, firesNow ->
            val day = if (firesNow) today else ReminderPlanning.tallinnDate(trigger)
            decideReminderDelivery(validator.validate(day), isSnooze = false, today = day).verdict()
        }
        val alarmIdentity = ReminderAlarmIdentity.id(payload.targetUid, payload.entryId, ReminderAlarmIdentity.Purpose.ALARM)
        val candidates = mutableListOf<WindowCandidate<ReminderPayload>>()
        settled.fireNow?.let { missed ->
            candidates += WindowCandidate(
                now,
                ReminderRolling.occurrenceRequestId(alarmIdentity, today),
                payload.copy(triggerMillis = missed, isSnooze = false, doseDay = today, snoozeCount = 0)
            )
        }
        if (!settled.stopped) {
            ReminderRolling.upcoming(settled.next, ReminderRolling.WINDOW_LIMIT, advance) { trigger ->
                val day = ReminderPlanning.tallinnDate(trigger)
                decideReminderDelivery(validator.validate(day), isSnooze = false, today = day).verdict()
            }.forEach { trigger ->
                val day = ReminderPlanning.tallinnDate(trigger)
                candidates += WindowCandidate(
                    trigger,
                    ReminderRolling.occurrenceRequestId(alarmIdentity, day),
                    payload.copy(triggerMillis = trigger, isSnooze = false, doseDay = day, snoozeCount = 0)
                )
            }
        }
        val snooze = course.snooze?.takeIf { it.triggerMillis > now }?.takeIf { snoozed ->
            val day = ReminderPlanning.tallinnDate(snoozed.triggerMillis)
            decideReminderDelivery(validator.validate(day), isSnooze = true, today = day, doseDay = snoozed.doseDay ?: day).displayNotification
        }
        snooze?.let { candidates += WindowCandidate(it.triggerMillis, snoozeRequestId(it.entryId, it.targetUid), it) }
        return CourseOutcome(version, course, settled, snooze, candidates)
    }

    private fun commitOutcomes(outcomes: Map<String, CourseOutcome>, window: List<WindowCandidate<ReminderPayload>>) {
        synchronized(lock) {
            for ((key, outcome) in outcomes) {
                if ((versions[key] ?: 0L) != outcome.version) continue
                val handed = window.filter { !it.value.isSnooze && courseKey(it.value.targetUid, it.value.entryId) == key }
                    .map { it.value.triggerMillis }
                val next = outcome.settled.next.takeUnless { outcome.settled.stopped }
                val updated = if (next == null && outcome.snooze == null) null
                else outcome.course.copy(next = next, handed = handed, snooze = outcome.snooze)
                putLocked(key, updated)
            }
        }
    }

    private suspend fun applyWindow(window: List<WindowCandidate<ReminderPayload>>, now: Long) {
        val keep = window.mapTo(HashSet()) { it.identifier }
        val pending = IosNotificationCenter.pendingRequests().filter { ReminderRolling.isReminderRequest(it.identifier) }
        IosNotificationCenter.removePending(
            pending.filter { it.identifier !in keep && !IosReminderTriggers.isImmediate(it.trigger) }.map { it.identifier }
        )
        val pendingById = pending.associateBy { it.identifier }
        val lang = profile.getLanguage()
        val account = reminderAccountUid(ReminderSyncRoles.auth, profile.get().firebaseUid)
        window.forEach { candidate ->
            val (title, body) = showingText(candidate.value, lang)
            val immediate = candidate.triggerMillis <= now
            val unchanged = pendingById[candidate.identifier]?.let { request ->
                !immediate && !IosReminderTriggers.isImmediate(request.trigger) &&
                    request.content.title == title && request.content.body == body &&
                    request.content.userInfo[IosNotificationCenter.USER_INFO_PAYLOAD] == candidate.value.encode() &&
                    IosNotificationCenter.accountOf(request) == account
            } == true
            if (unchanged) return@forEach
            val trigger = if (immediate) IosReminderTriggers.immediateTrigger() else IosReminderTriggers.calendarTrigger(candidate.triggerMillis)
            IosNotificationCenter.add(candidate.identifier, IosNotificationCenter.content(title, body, candidate.value, account), trigger)
        }
    }

    private suspend fun collapseDelivered() {
        val older = IosNotificationCenter.deliveredNotifications()
            .mapNotNull { shown -> IosNotificationCenter.payloadOf(shown.request)?.let { courseKey(it.targetUid, it.entryId) to shown } }
            .groupBy({ it.first }, { it.second })
            .values
            .flatMap { shown -> shown.sortedByDescending { it.date.timeIntervalSince1970 }.drop(1) }
            .map { it.request.identifier }
        IosNotificationCenter.removeDelivered(older)
    }

    private fun showingText(payload: ReminderPayload, lang: AppLanguage): Pair<String, String> {
        val medName = payload.medicationName.ifBlank { AppStrings.get("notif.med_default_name", lang) }
        val body = payload.notes.ifBlank { AppStrings.get("notif.med_body_default", lang) }
        val displayName = AppStrings.translateMedicationName(medName, lang, payload.isCustom)
        val personType = payload.targetUid?.let { personCache.getPersonType(it) }
        val personName = reminderPersonName(payload.targetUid, payload.targetName, personType, lang)
        val title = personName?.takeIf { it.isNotBlank() }?.let { "$it: $displayName" } ?: displayName
        return title to body
    }

    private inner class CourseValidator(private val payload: ReminderPayload, private val databaseOpen: Boolean) {
        private var looked = false
        private var lookupFailed = false
        private var local: MedicationEntry? = null

        suspend fun localEntry(): MedicationEntry? {
            if (!looked) {
                looked = true
                if (!databaseOpen) {
                    lookupFailed = true
                } else try {
                    local = medications.getMedicationEntryByFlexibleId(payload.remoteId ?: payload.entryId, payload.targetUid)
                        ?: medications.findCourseByMatch(
                            ReminderCourseRef(
                                payload.entryId, payload.remoteId, payload.medicationId, payload.startDate,
                                medicationName = payload.medicationName, isCustom = payload.isCustom
                            ),
                            payload.targetUid
                        )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "Local validation unavailable; delivering the payload", e) { "entry ${payload.entryId}" }
                    lookupFailed = true
                }
            }
            return local
        }

        suspend fun validate(day: String): ReminderValidation {
            val localEntry = localEntry()
            if (lookupFailed) return ReminderValidation.Unavailable
            return try {
                val taken = localEntry?.let { medications.getMedicationTakenLogForDate(it.id, day, payload.targetUid) != null } ?: false
                val personRemoved = localEntry == null && payload.targetUid != null &&
                    personCache.getPersonType(payload.targetUid) == null
                if (personRemoved) ReminderValidation.PersonRemoved else ReminderValidation.Available(localEntry, taken)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Local validation unavailable; delivering the payload", e) { "entry ${payload.entryId}" }
                ReminderValidation.Unavailable
            }
        }
    }

    private fun recordDelivered(targetUid: String?, alarmId: Long) {
        val course = synchronized(lock) { courses[courseKey(targetUid, alarmId)] } ?: return
        ReminderRolling.lastDelivered(course.handed, nowMillis())?.let { recordFired(targetUid, alarmId, it) }
    }

    private fun recordFired(targetUid: String?, alarmId: Long, triggerMillis: Long) {
        val last = ReminderFireLog.lastFired(fireLog, targetUid, alarmId)
        if (last == null || triggerMillis > last) ReminderFireLog.record(fireLog, targetUid, alarmId, triggerMillis)
    }

    private fun edit(key: String, transform: (PlannedCourse?) -> PlannedCourse?) {
        synchronized(lock) { putLocked(key, transform(courses[key])) }
    }

    private fun putLocked(key: String, course: PlannedCourse?) {
        if (course == null) courses.remove(key) else courses[key] = course
        versions[key] = ++versionCounter
        try {
            planStore.edit { if (course == null) remove(key) else putString(key, PLAN_JSON.encodeToString(PlannedCourse.serializer(), course)) }
        } catch (e: Exception) {
            AppLog.w(TAG, "Could not store the reminder plan", e)
        }
    }

    private fun loadPlan(): MutableMap<String, PlannedCourse> = try {
        planStore.all().mapNotNullTo(mutableListOf()) { (key, value) ->
            (value as? String)?.let { text -> runCatching { PLAN_JSON.decodeFromString(PlannedCourse.serializer(), text) }.getOrNull() }
                ?.let { key to it }
        }.toMap(mutableMapOf())
    } catch (e: Exception) {
        AppLog.w(TAG, "Could not read the reminder plan", e)
        mutableMapOf()
    }

    private fun removeCourseNotifications(entryId: Long, targetUid: String?) {
        val alarmIdentity = ReminderAlarmIdentity.id(targetUid, entryId, ReminderAlarmIdentity.Purpose.ALARM)
        val snoozeIdentity = ReminderAlarmIdentity.id(targetUid, entryId, ReminderAlarmIdentity.Purpose.SNOOZE)
        scope.launch {
            try {
                IosNotificationCenter.removePending(
                    IosNotificationCenter.pendingRequests().map { it.identifier }
                        .filter { ReminderRolling.belongsToCourse(it, alarmIdentity, snoozeIdentity) }
                )
                IosNotificationCenter.removeDelivered(
                    IosNotificationCenter.deliveredNotifications().map { it.request.identifier }
                        .filter { ReminderRolling.belongsToCourse(it, alarmIdentity, snoozeIdentity) }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Failed to dismiss a notification", e) { "entry $entryId" }
            }
        }
    }

    companion object {
        private const val TAG = "MedReminderScheduler"

        private val DEFAULT_REMINDER_TIME = kotlinx.datetime.LocalTime(8, 0)

        private const val TAKEN_LOG_TABLE = "medication_taken_log"
        private const val COURSES_TABLE = "medication_entries"

        private val PLAN_JSON = Json { ignoreUnknownKeys = true }

        fun alarmEntryId(entry: MedicationEntry): Long = ReminderPlanning.alarmEntryId(entry)

        internal fun courseKey(targetUid: String?, alarmId: Long): String = "${targetUid?.takeIf { it.isNotBlank() } ?: "self"}|$alarmId"

        internal fun snoozeRequestId(alarmId: Long, targetUid: String?): String =
            ReminderRolling.snoozeRequestId(ReminderAlarmIdentity.id(targetUid, alarmId, ReminderAlarmIdentity.Purpose.SNOOZE))
    }
}
