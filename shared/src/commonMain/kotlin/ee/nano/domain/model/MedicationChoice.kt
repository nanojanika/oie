package ee.nano.domain.model

data class PersonCourses(
    val person: PersonTarget,
    val courses: List<MedicationPeriodDisplay>
)

data class MedicationChoice(
    val courses: List<MedicationPeriodDisplay> = emptyList(),
    val chosenIds: Set<Long> = emptySet()
) {
    val canChoose: Boolean get() = courses.size > 1

    fun shown(periods: List<MedicationPeriodDisplay>): List<MedicationPeriodDisplay> =
        if (chosenIds.isEmpty()) periods else periods.filter { it.courseId in chosenIds }
}

fun medicationChoiceOf(known: PersonCourses?, context: SelectedAppContext): MedicationChoice {
    val chosen = context.chosenCourses[context.activePerson].orEmpty()
    if (known == null || known.person != context.activePerson) return MedicationChoice(chosenIds = chosen)
    return MedicationChoice(known.courses, chosen.intersect(known.courses.mapTo(HashSet()) { it.courseId }))
}

fun SelectedAppContext.withCourseToggled(courseId: Long): SelectedAppContext {
    val chosen = chosenCourses[activePerson].orEmpty()
    return withChosen(if (courseId in chosen) chosen - courseId else chosen + courseId)
}

fun SelectedAppContext.withEveryCourse(): SelectedAppContext = withChosen(emptySet())

private fun SelectedAppContext.withChosen(ids: Set<Long>): SelectedAppContext =
    copy(chosenCourses = if (ids.isEmpty()) chosenCourses - activePerson else chosenCourses + (activePerson to ids))
