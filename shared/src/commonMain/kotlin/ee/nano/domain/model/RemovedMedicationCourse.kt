package ee.nano.domain.model

data class RemovedMedicationCourse(
    val course: MedicationEntry,
    val takenLogs: List<MedicationTakenLog>,
    val targetUid: String?
) {
    val personKey: String? get() = targetUid
}
