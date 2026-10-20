package ee.nano.domain.model

sealed interface OutboxRow {
    val id: Long
    val updatedAt: Long
    val targetUid: String?

    data class Diary(val entry: DiaryEntry) : OutboxRow {
        override val id get() = entry.id
        override val updatedAt get() = entry.updatedAt
        override val targetUid get() = entry.targetUid
    }

    data class Quick(val mark: QuickMark) : OutboxRow {
        override val id get() = mark.id
        override val updatedAt get() = mark.updatedAt
        override val targetUid get() = mark.targetUid
    }

    data class Symptom(val mark: SymptomMark) : OutboxRow {
        override val id get() = mark.id
        override val updatedAt get() = mark.updatedAt
        override val targetUid get() = mark.targetUid
    }

    data class Record(val record: MedicationRecord) : OutboxRow {
        override val id get() = record.id
        override val updatedAt get() = record.updatedAt
        override val targetUid get() = record.targetUid
    }

    data class Course(val entry: MedicationEntry) : OutboxRow {
        override val id get() = entry.id
        override val updatedAt get() = entry.updatedAt
        override val targetUid get() = entry.targetUid
    }

    data class Taken(val log: MedicationTakenLog, val course: MedicationEntry) : OutboxRow {
        override val id get() = log.id
        override val updatedAt get() = log.updatedAt
        override val targetUid get() = course.targetUid
    }
}
