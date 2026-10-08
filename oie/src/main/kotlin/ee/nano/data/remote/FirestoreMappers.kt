package ee.nano.data.remote

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationReminderTime
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord

private fun stationIdOrDefault(raw: Long?): Int =
    OieStation.fromIdOrDefault(raw?.toInt() ?: OieStation.DEFAULT.id).id

fun DocumentSnapshot.toSymptomMark(): SymptomMark? {
    val id        = id.toLongOrNull() ?: getLong("id") ?: return null
    val date      = getString("date") ?: return null
    val notes     = getString("notes") ?: ""
    val createdAt = getSafeTimestamp("createdAt")
    val stationId = stationIdOrDefault(getLong("stationId"))
    return SymptomMark(id = id, date = date, notes = notes, createdAt = createdAt, stationId = stationId, updatedAt = updatedAtOf())
}

fun DocumentSnapshot.toMedicationEntry(): MedicationEntry? {
    val id                  = id.toLongOrNull() ?: getLong("id") ?: return null
    val medicationId        = getLong("medicationId") ?: return null
    val startDate           = getString("startDate") ?: return null
    val endDate             = getString("endDate")
    val statusStr           = getString("status") ?: MedicationStatus.ACTIVE.name
    val status              = runCatching { MedicationStatus.valueOf(statusStr) }.getOrDefault(MedicationStatus.ACTIVE)
    val notes               = getString("notes") ?: ""
    val createdAt           = getSafeTimestamp("createdAt")
    val reminderEnabled     = getBoolean("reminderEnabled") ?: false
    val reminderIntervalDays = getLong("reminderIntervalDays")?.toInt() ?: 1
    val reminderTime        = MedicationReminderTime.normalize(getString("reminderTime"))
    val targetUid           = getString("targetUid")
    val reminderTypeStr     = getString("reminderType") ?: ReminderType.DAYS.name
    val reminderType        = runCatching { ReminderType.valueOf(reminderTypeStr) }.getOrDefault(ReminderType.DAYS)
    val reminderWeekdays    = getString("reminderWeekdays") ?: ""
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
        updatedAt           = updatedAtOf()
    )
}

fun DocumentSnapshot.toMedicationRecord(): MedicationRecord? {
    val id          = id.toLongOrNull() ?: getLong("id") ?: return null
    val name        = getString("name") ?: return null
    val dosage      = getString("dosage") ?: ""
    val categoryStr = getString("category") ?: MedicationCategory.ANTIHISTAMINE.name
    val category    = runCatching { MedicationCategory.valueOf(categoryStr) }.getOrDefault(MedicationCategory.ANTIHISTAMINE)
    val icon        = getString("icon") ?: ""
    val isCustom    = getBoolean("isCustom") ?: false
    val targetUid   = getString("targetUid")
    val createdAt   = getSafeTimestamp("createdAt")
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
    val id                = id.toLongOrNull() ?: getLong("id") ?: return null
    val medicationEntryId = getLong("medicationEntryId") ?: return null
    val date              = getString("date") ?: return null
    val takenAt           = getSafeTimestamp("takenAt")
    val takenByUid        = getString("takenByUid")
    return MedicationTakenLog(
        id                = id,
        medicationEntryId = medicationEntryId,
        date              = date,
        takenAt           = takenAt,
        takenByUid        = takenByUid,
        updatedAt         = updatedAtOf()
    )
}

fun DocumentSnapshot.toQuickMark(): QuickMark? {
    val id        = id.toLongOrNull() ?: getLong("id") ?: return null
    val date      = getString("date") ?: return null
    val timeSlotStr = getString("timeSlot") ?: TimeSlot.FULL_DAY.name
    val timeSlot  = runCatching { TimeSlot.valueOf(timeSlotStr) }.getOrDefault(TimeSlot.FULL_DAY)
    val hour      = getLong("hour")?.toInt()
    val icon      = getString("icon") ?: return null
    val createdAt = getSafeTimestamp("createdAt")
    val stationId = stationIdOrDefault(getLong("stationId"))
    return QuickMark(id = id, date = date, timeSlot = timeSlot, hour = hour, icon = icon, createdAt = createdAt, stationId = stationId, updatedAt = updatedAtOf())
}

fun quickMarkToFirestore(mark: QuickMark, isCorrection: Boolean = false): Map<String, Any?> = quickMarkFields(mark) + if (isCorrection) {
    emptyMap()
} else {
    mapOf("createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp())
}

fun quickMarkOutboxToFirestore(mark: QuickMark): Map<String, Any?> =
    quickMarkFields(mark) + ("createdAt" to createdAtForUpload(mark.createdAt))

private fun quickMarkFields(mark: QuickMark): Map<String, Any?> = mapOf(
    "date"      to mark.date,
    "timeSlot"  to mark.timeSlot.name,
    "hour"      to mark.hour,
    "icon"      to mark.icon,
    "stationId" to mark.stationId
) + updatedAtField(mark.updatedAt)

internal fun updatedAtField(updatedAt: Long): Map<String, Any?> =
    if (updatedAt > 0) mapOf("updatedAt" to updatedAt) else emptyMap()

internal fun DocumentSnapshot.updatedAtOf(): Long = get("updatedAt").asLongOrNull()?.takeIf { it > 0 } ?: 0L

fun symptomMarkToFirestore(mark: SymptomMark): Map<String, Any?> = mapOf(
    "date"      to mark.date,
    "notes"     to mark.notes,
    "stationId" to mark.stationId,
    "createdAt" to createdAtForUpload(mark.createdAt)
) + updatedAtField(mark.updatedAt)

fun diaryEntryToFirestore(
    entry: DiaryEntry,
    symptoms: List<DiarySymptom>,
    allergens: List<AllergenEntry>,
    symptomRecords: List<SymptomRecord> = emptyList()
): Map<String, Any?> = mapOf(
    "date"            to entry.date,
    "timeSlot"        to entry.timeSlot.name,
    "hour"            to entry.hour,
    "overallSeverity" to entry.overallSeverity,
    "notes"           to entry.notes,
    "stationId"       to entry.stationId,
    "createdAt"       to createdAtForUpload(entry.createdAt),
    "symptoms"        to symptoms.map { symptom ->
        val record = symptomRecords.firstOrNull { it.id == symptom.symptomId }
        buildMap<String, Any> {
            put("symptomId", symptom.symptomId)
            symptom.severity?.let { put("severity", it) }
            if (record != null) {
                put("nameEt", record.nameEt)
                put("icon", record.icon)
                put("isCustom", record.isCustom)
            }
        }
    },
    "allergens"       to allergens.map { allergen ->
        mapOf(
            "name"     to allergen.name,
            "category" to allergen.category.name,
            "severity" to allergen.severity
        )
    }
) + updatedAtField(entry.updatedAt)

fun diaryEntryWithDetailsFromFirestore(
    documentId: String,
    data: Map<String, Any?>
): DiaryEntryWithDetails? {
    val id              = documentId.toLongOrNull() ?: data["id"].asLongOrNull() ?: return null
    val date            = data["date"] as? String ?: return null
    val timeSlotStr     = data["timeSlot"] as? String ?: TimeSlot.FULL_DAY.name
    val timeSlot        = runCatching { TimeSlot.valueOf(timeSlotStr) }.getOrDefault(TimeSlot.FULL_DAY)
    val hour            = data["hour"].asLongOrNull()?.toInt()
    val overallSeverity = data["overallSeverity"].asLongOrNull()?.toInt() ?: 5
    val notes           = data["notes"] as? String ?: ""
    val createdAt = data["createdAt"].asLongOrNull() ?: System.currentTimeMillis()
    val stationId = stationIdOrDefault(data["stationId"].asLongOrNull())
    val entry = DiaryEntry(
        id              = id,
        date            = date,
        timeSlot        = timeSlot,
        hour            = hour,
        overallSeverity = overallSeverity,
        notes           = notes,
        createdAt       = createdAt,
        stationId       = stationId,
        updatedAt       = data["updatedAt"].asLongOrNull()?.takeIf { it > 0 } ?: 0L
    )
    val symptoms = (data["symptoms"] as? List<*>).orEmpty().mapNotNull { raw ->
        val item = raw as? Map<*, *> ?: return@mapNotNull null
        val symptomId = item["symptomId"].asLongOrNull() ?: return@mapNotNull null
        val severity = item["severity"].asLongOrNull()?.takeIf { it in 1L..5L }?.toInt()
        DiarySymptom(
            diaryEntryId = id,
            symptomId    = symptomId,
            severity     = severity
        )
    }
    val symptomRecords = (data["symptoms"] as? List<*>).orEmpty().mapNotNull { raw ->
        val item = raw as? Map<*, *> ?: return@mapNotNull null
        val symptomId = item["symptomId"].asLongOrNull() ?: return@mapNotNull null
        val nameEt = item["nameEt"] as? String ?: return@mapNotNull null
        val icon = item["icon"] as? String ?: ""
        val isCustom = item["isCustom"] as? Boolean ?: false
        SymptomRecord(id = symptomId, nameEt = nameEt, icon = icon, isCustom = isCustom)
    }.distinctBy { it.id }
    val allergens = (data["allergens"] as? List<*>).orEmpty().mapNotNull { raw ->
        val item = raw as? Map<*, *> ?: return@mapNotNull null
        val name = item["name"] as? String ?: return@mapNotNull null
        val categoryStr = item["category"] as? String ?: AllergenCategory.OTHER.name
        val category = runCatching { AllergenCategory.valueOf(categoryStr) }.getOrDefault(AllergenCategory.OTHER)
        val severity = item["severity"].asLongOrNull()?.toInt() ?: 3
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
    diaryEntryWithDetailsFromFirestore(id, data ?: emptyMap())

fun DocumentSnapshot.toDiaryEntry(): DiaryEntry? {
    return toDiaryEntryWithDetails()?.entry
}

internal fun firestoreTimestampOf(millis: Long): Timestamp =
    Timestamp(Math.floorDiv(millis, 1000L), (Math.floorMod(millis, 1000L) * 1_000_000L).toInt())

private const val MAX_FIRESTORE_MILLIS = 253_402_300_799_999L

internal fun createdAtForUpload(millis: Long): Any =
    if (millis in 1..MAX_FIRESTORE_MILLIS) firestoreTimestampOf(millis)
    else com.google.firebase.firestore.FieldValue.serverTimestamp()

fun DocumentSnapshot.getSafeTimestamp(field: String): Long {
    val value = get(field)
    return when (value) {
        is Timestamp -> value.toDate().time
        is Number -> value.toLong()
        else -> System.currentTimeMillis()
    }
}

fun DocumentSnapshot.toLinkedChild(colorIndex: Int): LinkedChild {
    val uid      = id
    val nickname = getString("nickname") ?: ""
    val avatar   = getString("avatar") ?: "🦊"
    return LinkedChild(uid = uid, nickname = nickname, avatar = avatar, colorIndex = colorIndex)
}

fun DocumentSnapshot.toDependentPerson(colorIndex: Int): DependentPerson {
    val depId    = id
    val nickname = getString("nickname") ?: ""
    val avatar   = getString("avatar") ?: "🦊"
    return DependentPerson(id = depId, nickname = nickname, avatar = avatar, colorIndex = colorIndex)
}

private fun Any?.asLongOrNull(): Long? = when (this) {
    is Timestamp -> toDate().time
    is Long -> this
    is Int -> toLong()
    is Double -> toLong()
    is Float -> toLong()
    is Number -> toLong()
    is String -> toLongOrNull()
    else -> null
}
