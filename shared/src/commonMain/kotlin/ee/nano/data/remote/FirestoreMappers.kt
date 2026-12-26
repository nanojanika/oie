package ee.nano.data.remote

import dev.gitlive.firebase.firestore.Timestamp
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldValue
import ee.nano.data.remote.FirestoreFields as F
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.MedicationStatus.ACTIVE
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.ReminderType.DAYS
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.enum.TimeSlot.FULL_DAY
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.statusOn
import ee.nano.sync.KeptTimestamp
import ee.nano.sync.rawData
import ee.nano.sync.readable
import ee.nano.util.enumOrNull
import kotlin.time.Clock

private fun stationIdOrDefault(raw: Long?): Int =
    PollenStation.fromIdOrDefault(raw?.toInt() ?: PollenStation.DEFAULT.id).id

fun DocumentSnapshot.toSymptomMark(): SymptomMark? {
    val id        = id.toLongOrNull() ?: getLong(F.ID) ?: return null
    val date      = getString(F.DATE) ?: return null
    val notes     = getString(F.NOTES) ?: ""
    val createdAt = getSafeTimestamp(F.CREATED_AT)
    val stationId = stationIdOrDefault(getLong(F.STATION))
    return SymptomMark(
        id = id, date = date, notes = notes, createdAt = createdAt, stationId = stationId, updatedAt = updatedAtOf(),
        authorUid = getString(F.AUTHOR_UID), marked = getBoolean(F.MARKED) ?: true
    )
}

fun DocumentSnapshot.toMedicationEntry(): MedicationEntry? {
    val id                  = id.toLongOrNull() ?: getLong(F.ID) ?: return null
    val medicationId        = getLong(F.MEDICATION_ID) ?: return null
    val startDate           = getString(F.START_DATE) ?: return null
    val endDate             = getString(F.END_DATE)
    val statusStr           = getString(F.STATUS) ?: ACTIVE.name
    val status              = enumOrNull<MedicationStatus>(statusStr) ?: ACTIVE
    val notes               = getString(F.NOTES) ?: ""
    val createdAt           = getSafeTimestamp(F.CREATED_AT)
    val reminderEnabled     = getBoolean(F.REMINDER_ENABLED) ?: false
    val reminderIntervalDays = getLong(F.REMINDER_INTERVAL_DAYS)?.toInt() ?: 1
    val reminderTime        = MedicationReminderTime.normalize(getString(F.REMINDER_TIME))
    val targetUid           = getString(F.TARGET_UID)
    val reminderTypeStr     = getString(F.REMINDER_TYPE) ?: DAYS.name
    val reminderType        = enumOrNull<ReminderType>(reminderTypeStr) ?: DAYS
    val reminderWeekdays    = getString(F.REMINDER_WEEKDAYS) ?: ""
    return MedicationEntry(
        id                  = id,
        medicationId        = medicationId,
        startDate           = startDate,
        endDate             = endDate,
        status              = status,
        notes               = notes,
        createdAt           = createdAt,
        reminderEnabled     = reminderEnabled,
        reminderIntervalDays = reminderIntervalDays,
        reminderTime        = reminderTime,
        targetUid           = targetUid,
        reminderType        = reminderType,
        reminderWeekdays    = reminderWeekdays,
        remoteId            = id,
        updatedAt           = updatedAtOf(),
        authorUid           = getString(F.AUTHOR_UID)
    )
}

fun DocumentSnapshot.toMedicationRecord(): MedicationRecord? {
    val id          = id.toLongOrNull() ?: getLong(F.ID) ?: return null
    val name        = getString(F.NAME) ?: return null
    val dosage      = getString(F.DOSAGE) ?: ""
    val categoryStr = getString(F.CATEGORY) ?: MedicationCategory.ANTIHISTAMINE.name
    val category    = enumOrNull<MedicationCategory>(categoryStr) ?: MedicationCategory.OTHER
    val icon        = getString(F.ICON) ?: ""
    val isCustom    = getBoolean(F.IS_CUSTOM) ?: false
    val targetUid   = getString(F.TARGET_UID)
    val createdAt   = getSafeTimestamp(F.CREATED_AT)
    return MedicationRecord(
        id        = id,
        name      = name,
        dosage    = dosage,
        category  = category,
        icon      = icon,
        isCustom  = isCustom,
        targetUid = targetUid,
        createdAt = createdAt,
        updatedAt = updatedAtOf()
    )
}

fun DocumentSnapshot.toMedicationTakenLog(): MedicationTakenLog? {
    val id                = id.toLongOrNull() ?: getLong(F.ID) ?: return null
    val medicationEntryId = getLong(F.MEDICATION_ENTRY_ID) ?: return null
    val date              = getString(F.DATE) ?: return null
    val takenAt           = getSafeTimestamp(F.TAKEN_AT)
    val takenByUid        = getString(F.TAKEN_BY_UID)
    return MedicationTakenLog(
        id                = id,
        medicationEntryId = medicationEntryId,
        date              = date,
        takenAt           = takenAt,
        takenByUid        = takenByUid,
        updatedAt         = updatedAtOf()
    )
}

fun medicationEntryToFirestore(entry: MedicationEntry, today: String): Map<String, Any?> = mapOf(
    F.MEDICATION_ID          to entry.medicationId,
    F.START_DATE             to entry.startDate,
    F.END_DATE               to entry.endDate,
    F.STATUS                 to entry.statusOn(today).name,
    F.NOTES                  to entry.notes,
    F.CREATED_AT             to createdAtForUpload(entry.createdAt),
    F.REMINDER_ENABLED       to entry.reminderEnabled,
    F.REMINDER_INTERVAL_DAYS to entry.reminderIntervalDays,
    F.REMINDER_TIME          to entry.reminderTime,
    F.TARGET_UID             to entry.targetUid,
    F.REMINDER_TYPE          to entry.reminderType.name,
    F.REMINDER_WEEKDAYS      to entry.reminderWeekdays
) + updatedAtField(entry.updatedAt) + authorField(entry.authorUid)

fun medicationRecordToFirestore(record: MedicationRecord): Map<String, Any?> = mapOf(
    F.NAME       to record.name,
    F.DOSAGE     to record.dosage,
    F.CATEGORY   to record.category.name,
    F.ICON       to record.icon,
    F.IS_CUSTOM  to record.isCustom,
    F.TARGET_UID to record.targetUid,
    F.CREATED_AT to createdAtForUpload(record.createdAt)
) + updatedAtField(record.updatedAt)

fun medicationTakenLogToFirestore(log: MedicationTakenLog): Map<String, Any?> = mapOf(
    F.MEDICATION_ENTRY_ID to log.medicationEntryId,
    F.DATE                to log.date,
    F.TAKEN_AT            to FieldValue.serverTimestamp,
    F.TAKEN_BY_UID        to log.takenByUid
) + updatedAtField(log.updatedAt)

fun DocumentSnapshot.toQuickMark(): QuickMark? {
    val id        = id.toLongOrNull() ?: getLong(F.ID) ?: return null
    val date      = getString(F.DATE) ?: return null
    val timeSlotStr = getString(F.TIME_SLOT) ?: FULL_DAY.name
    val timeSlot  = enumOrNull<TimeSlot>(timeSlotStr) ?: FULL_DAY
    val hour      = getLong(F.HOUR)?.toInt()
    val icon      = getString(F.ICON) ?: return null
    val createdAt = getSafeTimestamp(F.CREATED_AT)
    val stationId = stationIdOrDefault(getLong(F.STATION))
    return QuickMark(id = id, date = date, timeSlot = timeSlot, hour = hour, icon = icon, createdAt = createdAt, stationId = stationId, updatedAt = updatedAtOf())
}

fun quickMarkToFirestore(mark: QuickMark, isCorrection: Boolean = false): Map<String, Any?> = quickMarkFields(mark) + if (isCorrection) {
    emptyMap()
} else {
    mapOf(F.CREATED_AT to FieldValue.serverTimestamp)
}

fun quickMarkOutboxToFirestore(mark: QuickMark): Map<String, Any?> =
    quickMarkFields(mark) + (F.CREATED_AT to createdAtForUpload(mark.createdAt))

private fun quickMarkFields(mark: QuickMark): Map<String, Any?> = mapOf(
    F.DATE       to mark.date,
    F.TIME_SLOT  to mark.timeSlot.name,
    F.HOUR       to mark.hour,
    F.ICON       to mark.icon,
    F.STATION    to mark.stationId
) + updatedAtField(mark.updatedAt)

internal fun authorField(authorUid: String?): Map<String, Any?> =
    if (authorUid.isNullOrBlank()) emptyMap() else mapOf(F.AUTHOR_UID to authorUid)

internal fun updatedAtField(updatedAt: Long): Map<String, Any?> =
    if (updatedAt > 0) mapOf(F.UPDATED_AT to updatedAt) else emptyMap()

internal fun DocumentSnapshot.updatedAtOf(): Long = getTimestampOrLong(F.UPDATED_AT)?.takeIf { it > 0 } ?: 0L

fun symptomMarkToFirestore(mark: SymptomMark): Map<String, Any?> = mapOf(
    F.DATE       to mark.date,
    F.NOTES      to mark.notes,
    F.STATION    to mark.stationId,
    F.CREATED_AT to createdAtForUpload(mark.createdAt),
    F.MARKED     to mark.marked
) + updatedAtField(mark.updatedAt) + authorField(mark.authorUid)

fun diaryEntryToFirestore(
    entry: DiaryEntry,
    symptoms: List<DiarySymptom>,
    allergens: List<AllergenEntry>,
    symptomRecords: List<SymptomRecord> = emptyList()
): Map<String, Any?> = mapOf(
    F.DATE             to entry.date,
    F.TIME_SLOT        to entry.timeSlot.name,
    F.HOUR             to entry.hour,
    F.OVERALL_SEVERITY to entry.overallSeverity,
    F.NOTES            to entry.notes,
    F.STATION          to entry.stationId,
    F.CREATED_AT       to createdAtForUpload(entry.createdAt),
    F.SYMPTOMS         to symptoms.map { symptom ->
        val record = symptomRecords.firstOrNull { it.id == symptom.symptomId }
        buildMap<String, Any> {
            put(F.SYMPTOM_ID, symptom.symptomId)
            symptom.severity?.let { put(F.SEVERITY, it) }
            if (record != null) {
                put(F.NAME_ET, record.nameEt)
                put(F.ICON, record.icon)
                put(F.IS_CUSTOM, record.isCustom)
            }
        }
    },
    F.ALLERGENS        to allergens.map { allergen ->
        mapOf(
            F.NAME     to allergen.name,
            F.CATEGORY to allergen.category.name,
            F.SEVERITY to allergen.severity
        )
    }
) + updatedAtField(entry.updatedAt) + authorField(entry.authorUid)

fun diaryEntryWithDetailsFromFirestore(
    documentId: String,
    data: Map<String, Any?>
): DiaryEntryWithDetails? {
    val id              = documentId.toLongOrNull() ?: data[F.ID].asLongOrNull() ?: return null
    val date            = data[F.DATE] as? String ?: return null
    val timeSlotStr     = data[F.TIME_SLOT] as? String ?: FULL_DAY.name
    val timeSlot        = enumOrNull<TimeSlot>(timeSlotStr) ?: FULL_DAY
    val hour            = data[F.HOUR].asLongOrNull()?.toInt()
    val overallSeverity = data[F.OVERALL_SEVERITY].asLongOrNull()?.toInt() ?: 5
    val notes           = data[F.NOTES] as? String ?: ""
    val createdAt = data[F.CREATED_AT].asLongOrNull() ?: Clock.System.now().toEpochMilliseconds()
    val stationId = stationIdOrDefault(data[F.STATION].asLongOrNull())
    val entry = DiaryEntry(
        id              = id,
        date            = date,
        timeSlot        = timeSlot,
        hour            = hour,
        overallSeverity = overallSeverity,
        notes           = notes,
        createdAt       = createdAt,
        stationId       = stationId,
        updatedAt       = data[F.UPDATED_AT].asLongOrNull()?.takeIf { it > 0 } ?: 0L,
        authorUid       = (data[F.AUTHOR_UID] as? String)?.takeIf { it.isNotBlank() }
    )
    val symptoms = (data[F.SYMPTOMS] as? List<*>).orEmpty().mapNotNull { raw ->
        val item = raw as? Map<*, *> ?: return@mapNotNull null
        val symptomId = item[F.SYMPTOM_ID].asLongOrNull() ?: return@mapNotNull null
        val severity = item[F.SEVERITY].asLongOrNull()?.takeIf { it in 1L..5L }?.toInt()
        DiarySymptom(
            diaryEntryId = id,
            symptomId    = symptomId,
            severity     = severity
        )
    }
    val symptomRecords = (data[F.SYMPTOMS] as? List<*>).orEmpty().mapNotNull { raw ->
        val item = raw as? Map<*, *> ?: return@mapNotNull null
        val symptomId = item[F.SYMPTOM_ID].asLongOrNull() ?: return@mapNotNull null
        val nameEt = item[F.NAME_ET] as? String ?: return@mapNotNull null
        val icon = item[F.ICON] as? String ?: ""
        val isCustom = item[F.IS_CUSTOM] as? Boolean ?: false
        SymptomRecord(id = symptomId, nameEt = nameEt, icon = icon, isCustom = isCustom)
    }.distinctBy { it.id }
    val allergens = (data[F.ALLERGENS] as? List<*>).orEmpty().mapNotNull { raw ->
        val item = raw as? Map<*, *> ?: return@mapNotNull null
        val name = item[F.NAME] as? String ?: return@mapNotNull null
        val categoryStr = item[F.CATEGORY] as? String ?: AllergenCategory.OTHER.name
        val category = enumOrNull<AllergenCategory>(categoryStr) ?: AllergenCategory.OTHER
        val severity = item[F.SEVERITY].asLongOrNull()?.toInt() ?: 3
        AllergenEntry(
            diaryEntryId = id,
            name         = name,
            category     = category,
            severity     = severity
        )
    }
    return DiaryEntryWithDetails(entry, symptoms, allergens, symptomRecords)
}

fun DocumentSnapshot.toDiaryEntryWithDetails(): DiaryEntryWithDetails? =
    diaryEntryWithDetailsFromFirestore(id, rawData()?.readable().orEmpty())

internal fun firestoreTimestampOf(millis: Long): Timestamp =
    if (millis >= 0 || millis % 1_000L == 0L) {
        Timestamp(millis / 1_000L, ((millis % 1_000L) * 1_000_000L).toInt())
    } else {
        Timestamp(millis / 1_000L - 1L, (((millis % 1_000L) + 1_000L) * 1_000_000L).toInt())
    }

private const val MAX_FIRESTORE_MILLIS = 253_402_300_799_999L

internal fun createdAtForUpload(millis: Long): Any =
    if (millis in 1..MAX_FIRESTORE_MILLIS) firestoreTimestampOf(millis)
    else FieldValue.serverTimestamp

fun DocumentSnapshot.getSafeTimestamp(field: String): Long {
    return getTimestampOrLong(field) ?: Clock.System.now().toEpochMilliseconds()
}

private fun DocumentSnapshot.getTimestampOrLong(field: String): Long? =
    runCatching { get<Timestamp?>(field)?.let { it.seconds * 1_000L + it.nanoseconds / 1_000_000L } }.getOrNull()
        ?: getLong(field)

private fun Any?.asLongOrNull(): Long? = when (this) {
    is Timestamp -> seconds * 1_000L + nanoseconds / 1_000_000L
    is KeptTimestamp -> seconds * 1_000L + nanoseconds / 1_000_000L
    is Long -> this
    is Int -> toLong()
    is Double -> toLong()
    is Float -> toLong()
    is Number -> toLong()
    is String -> toLongOrNull()
    else -> null
}
