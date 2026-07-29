package ee.nano.data.remote

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark

data class DiaryEntryWithDetails(
    val entry: DiaryEntry,
    val symptoms: List<DiarySymptom>,
    val allergens: List<AllergenEntry>
)

fun DocumentSnapshot.toSymptomMark(): SymptomMark? {
    val id        = id.toLongOrNull() ?: getLong("id") ?: return null
    val date      = getString("date") ?: return null
    val notes     = getString("notes") ?: ""
    val createdAt = getTimestamp("createdAt")?.toDate()?.time ?: getLong("createdAt") ?: System.currentTimeMillis()
    return SymptomMark(id = id, date = date, notes = notes, createdAt = createdAt)
}

fun DocumentSnapshot.toMedicationEntry(): MedicationEntry? {
    val id                  = id.toLongOrNull() ?: getLong("id") ?: return null
    val medicationId        = getLong("medicationId") ?: return null
    val startDate           = getString("startDate") ?: return null
    val endDate             = getString("endDate")
    val statusStr           = getString("status") ?: MedicationStatus.ACTIVE.name
    val status              = runCatching { MedicationStatus.valueOf(statusStr) }.getOrDefault(MedicationStatus.ACTIVE)
    val notes               = getString("notes") ?: ""
    val createdAt           = getTimestamp("createdAt")?.toDate()?.time ?: getLong("createdAt") ?: System.currentTimeMillis()
    val reminderEnabled     = getBoolean("reminderEnabled") ?: false
    val reminderIntervalDays = getLong("reminderIntervalDays")?.toInt() ?: 1
    val reminderTime        = getString("reminderTime") ?: "08:00"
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
        reminderWeekdays    = reminderWeekdays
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
    val createdAt   = getTimestamp("createdAt")?.toDate()?.time ?: getLong("createdAt") ?: System.currentTimeMillis()
    return MedicationRecord(
        id        = id,
        name      = name,
        dosage    = dosage,
        category  = category,
        icon      = icon,
        isCustom  = isCustom,
        targetUid = targetUid,
        createdAt = createdAt
    )
}

fun DocumentSnapshot.toMedicationTakenLog(): MedicationTakenLog? {
    val id                = id.toLongOrNull() ?: getLong("id") ?: return null
    val medicationEntryId = getLong("medicationEntryId") ?: return null
    val date              = getString("date") ?: return null
    val takenAt           = getTimestamp("takenAt")?.toDate()?.time ?: getLong("takenAt") ?: System.currentTimeMillis()
    val takenByUid        = getString("takenByUid")
    return MedicationTakenLog(
        id                = id,
        medicationEntryId = medicationEntryId,
        date              = date,
        takenAt           = takenAt,
        takenByUid        = takenByUid
    )
}

fun DocumentSnapshot.toQuickMark(): QuickMark? {
    val id        = id.toLongOrNull() ?: getLong("id") ?: return null
    val date      = getString("date") ?: return null
    val timeSlotStr = getString("timeSlot") ?: TimeSlot.FULL_DAY.name
    val timeSlot  = runCatching { TimeSlot.valueOf(timeSlotStr) }.getOrDefault(TimeSlot.FULL_DAY)
    val hour      = getLong("hour")?.toInt()
    val icon      = getString("icon") ?: return null
    val createdAt = getTimestamp("createdAt")?.toDate()?.time ?: getLong("createdAt") ?: System.currentTimeMillis()
    return QuickMark(id = id, date = date, timeSlot = timeSlot, hour = hour, icon = icon, createdAt = createdAt)
}

fun diaryEntryToFirestore(
    entry: DiaryEntry,
    symptoms: List<DiarySymptom>,
    allergens: List<AllergenEntry>
): Map<String, Any?> = mapOf(
    "date"            to entry.date,
    "timeSlot"        to entry.timeSlot.name,
    "hour"            to entry.hour,
    "overallSeverity" to entry.overallSeverity,
    "notes"           to entry.notes,
    "createdAt"       to com.google.firebase.firestore.FieldValue.serverTimestamp(),
    "symptoms"        to symptoms.map { symptom ->
        mapOf(
            "symptomId" to symptom.symptomId,
            "severity"  to symptom.severity
        )
    },
    "allergens"       to allergens.map { allergen ->
        mapOf(
            "name"     to allergen.name,
            "category" to allergen.category.name,
            "severity" to allergen.severity
        )
    }
)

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
    val createdAtRaw    = data["createdAt"]
    val createdAt       = when (createdAtRaw) {
        is Timestamp -> createdAtRaw.toDate().time
        is Long -> createdAtRaw
        else -> System.currentTimeMillis()
    }
    val entry = DiaryEntry(
        id              = id,
        date            = date,
        timeSlot        = timeSlot,
        hour            = hour,
        overallSeverity = overallSeverity,
        notes           = notes,
        createdAt       = createdAt
    )
    val symptoms = (data["symptoms"] as? List<*>).orEmpty().mapNotNull { raw ->
        val item = raw as? Map<*, *> ?: return@mapNotNull null
        val symptomId = item["symptomId"].asLongOrNull() ?: return@mapNotNull null
        val severity = item["severity"].asLongOrNull()?.toInt() ?: 3
        DiarySymptom(
            diaryEntryId = id,
            symptomId    = symptomId,
            severity     = severity
        )
    }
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
    return DiaryEntryWithDetails(entry, symptoms, allergens)
}

fun DocumentSnapshot.toDiaryEntryWithDetails(): DiaryEntryWithDetails? =
    diaryEntryWithDetailsFromFirestore(id, data ?: emptyMap())

fun DocumentSnapshot.toDiaryEntry(): DiaryEntry? {
    return toDiaryEntryWithDetails()?.entry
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
    is Long -> this
    is Int -> toLong()
    is Double -> toLong()
    is Float -> toLong()
    is Number -> toLong()
    is String -> toLongOrNull()
    else -> null
}
