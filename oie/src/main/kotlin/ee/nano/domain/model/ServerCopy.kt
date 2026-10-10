package ee.nano.domain.model

sealed interface ServerCopy {
    val updatedAt: Long

    data class Quick(val mark: QuickMark) : ServerCopy { override val updatedAt get() = mark.updatedAt }
    data class Symptom(val mark: SymptomMark) : ServerCopy { override val updatedAt get() = mark.updatedAt }
    data class Diary(val details: DiaryEntryWithDetails) : ServerCopy { override val updatedAt get() = details.entry.updatedAt }
    data class Record(val record: MedicationRecord) : ServerCopy { override val updatedAt get() = record.updatedAt }
    data class Course(val entry: MedicationEntry) : ServerCopy { override val updatedAt get() = entry.updatedAt }

    data class Taken(val log: MedicationTakenLog) : ServerCopy { override val updatedAt get() = log.updatedAt }

    data class Unreadable(override val updatedAt: Long) : ServerCopy
}
