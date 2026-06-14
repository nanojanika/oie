package ee.nano.data.remote

import com.google.firebase.firestore.DocumentSnapshot
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark

fun DocumentSnapshot.toSymptomMark(): SymptomMark? {
    val id        = id.toLongOrNull() ?: getLong("id") ?: return null
    val date      = getString("date") ?: return null
    val notes     = getString("notes") ?: ""
    val createdAt = getLong("createdAt") ?: System.currentTimeMillis()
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
    val createdAt           = getLong("createdAt") ?: System.currentTimeMillis()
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
    val createdAt   = getLong("createdAt") ?: System.currentTimeMillis()
    return MedicationRecord(
        id        = id,
        name      = name,
        dosage    = dosage,
        category  = category,
        icon      = icon,
        isCustom  = isCustom,
        createdAt = createdAt
    )
}

fun DocumentSnapshot.toMedicationTakenLog(): MedicationTakenLog? {
    val id                = id.toLongOrNull() ?: getLong("id") ?: return null
    val medicationEntryId = getLong("medicationEntryId") ?: return null
    val date              = getString("date") ?: return null
    val takenAt           = getLong("takenAt") ?: System.currentTimeMillis()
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
    val createdAt = getLong("createdAt") ?: System.currentTimeMillis()
    return QuickMark(id = id, date = date, timeSlot = timeSlot, hour = hour, icon = icon, createdAt = createdAt)
}

fun DocumentSnapshot.toDiaryEntry(): DiaryEntry? {
    val id            = id.toLongOrNull() ?: getLong("id") ?: return null
    val date          = getString("date") ?: return null
    val timeSlotStr   = getString("timeSlot") ?: TimeSlot.FULL_DAY.name
    val timeSlot      = runCatching { TimeSlot.valueOf(timeSlotStr) }.getOrDefault(TimeSlot.FULL_DAY)
    val hour          = getLong("hour")?.toInt()
    val overallSeverity = getLong("overallSeverity")?.toInt() ?: 5
    val notes         = getString("notes") ?: ""
    val createdAt     = getLong("createdAt") ?: System.currentTimeMillis()
    return DiaryEntry(
        id              = id,
        date            = date,
        timeSlot        = timeSlot,
        hour            = hour,
        overallSeverity = overallSeverity,
        notes           = notes,
        createdAt       = createdAt
    )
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
