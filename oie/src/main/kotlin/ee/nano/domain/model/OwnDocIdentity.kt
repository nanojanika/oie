package ee.nano.domain.model

import ee.nano.domain.enum.TimeSlot

sealed interface OwnDocIdentity {
    val docId: Long
}

data class OwnMarkIdentity(override val docId: Long, val date: String, val createdAt: Long) : OwnDocIdentity

data class OwnQuickMarkIdentity(override val docId: Long, val date: String, val icon: String, val timeSlot: TimeSlot, val hour: Int?) :
    OwnDocIdentity

data class OwnEntryIdentity(override val docId: Long, val date: String, val createdAt: Long) : OwnDocIdentity

data class OwnCourseIdentity(override val docId: Long, val createdAt: Long, val startDate: String, val medicationName: String?) :
    OwnDocIdentity

data class OwnTakenIdentity(override val docId: Long, val course: OwnCourseIdentity, val date: String) : OwnDocIdentity

data class SweptOwnRecord(
    val identity: OwnDocIdentity,
    val mark: SymptomMark? = null,
    val quickMark: QuickMark? = null,
    val entry: DiaryEntryWithRows? = null,
    val course: MedicationEntry? = null,
    val takenLogs: List<MedicationTakenLog> = emptyList()
)

data class SweptTargetCourse(val identity: OwnCourseIdentity, val course: MedicationEntry, val takenLogs: List<MedicationTakenLog>)
