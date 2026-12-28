package ee.nano.domain.model

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MedicationChoiceTest {

    private val mari = PersonTarget.LinkedChild("mari")
    private val spring = course(1L, "Zyrtec", "2026-04-01", "2026-05-31")
    private val autumn = course(2L, "Zyrtec", "2026-09-01", "2026-09-30")
    private val overlapping = course(3L, "Desloratadiin", "2026-05-01", null)
    private val all = listOf(overlapping, autumn, spring)
    private val known = PersonCourses(mari, all)

    private fun course(id: Long, name: String, start: String, end: String?) = MedicationPeriodDisplay(
        medicationName = name,
        category = MedicationCategory.ANTIHISTAMINE,
        startDate = start,
        endDate = end,
        status = MedicationStatus.ACTIVE,
        isCustom = false,
        courseId = id
    )

    private fun context(vararg ids: Long, person: PersonTarget = mari) = ids.fold(SelectedAppContext(activePerson = person)) { context, id ->
        context.withCourseToggled(id)
    }

    private fun shown(context: SelectedAppContext, courses: PersonCourses? = known, periods: List<MedicationPeriodDisplay> = all) =
        medicationChoiceOf(courses, context).shown(periods).map { it.courseId }

    @Test
    fun `without a choice every course is shown`() {
        assertEquals(listOf(3L, 2L, 1L), shown(context()))
    }

    @Test
    fun `one or several courses are shown - also two of the same medicine apart`() {
        assertEquals(listOf(1L), shown(context(1L)))
        assertEquals(listOf(2L), shown(context(2L)))
        assertEquals(listOf(3L, 1L), shown(context(1L, 3L)))
        assertEquals(listOf(3L, 2L, 1L), shown(context(1L, 2L, 3L)))
    }

    @Test
    fun `taking the last tick away shows every course again`() {
        val emptied = context(1L).withCourseToggled(1L)
        assertEquals(emptyMap(), emptied.chosenCourses)
        assertEquals(listOf(3L, 2L, 1L), shown(emptied))
        assertEquals(listOf(3L, 2L, 1L), shown(context(1L, 3L).withEveryCourse()))
    }

    @Test
    fun `a chosen course outside the period leaves nothing to show - not the other courses`() {
        assertEquals(emptyList(), shown(context(2L), periods = listOf(overlapping, spring)))
    }

    @Test
    fun `a deleted course leaves the choice and every course is shown when none is left`() {
        val left = PersonCourses(mari, listOf(overlapping, spring))
        assertEquals(setOf(1L), medicationChoiceOf(left, context(1L, 2L)).chosenIds)
        assertEquals(listOf(3L, 1L), shown(context(2L), courses = left, periods = left.courses))
    }

    @Test
    fun `while the person's courses are not known the choice still holds`() {
        val chosen = context(1L)
        assertEquals(listOf(1L), shown(chosen, courses = null))
        assertEquals(listOf(1L), shown(chosen, courses = PersonCourses(PersonTarget.Self, emptyList())))
        assertFalse(medicationChoiceOf(null, chosen).canChoose)
        assertEquals(setOf(1L), medicationChoiceOf(known, chosen).chosenIds)
    }

    @Test
    fun `a choice belongs to one person`() {
        val vanaema = PersonTarget.ManagedDependent("vanaema")
        val both = context(1L).copy(activePerson = vanaema).withCourseToggled(9L)
        assertEquals(setOf(9L), both.chosenCourses[vanaema])
        assertEquals(setOf(1L), both.chosenCourses[mari])
        assertEquals(emptySet(), medicationChoiceOf(PersonCourses(PersonTarget.Self, all), both.copy(activePerson = PersonTarget.Self)).chosenIds)
        assertEquals(listOf(1L), shown(both.withEveryCourse().copy(activePerson = mari)))
    }

    @Test
    fun `there is something to choose from two courses on`() {
        fun canChoose(vararg courses: MedicationPeriodDisplay) = medicationChoiceOf(PersonCourses(mari, courses.toList()), context()).canChoose
        assertFalse(canChoose())
        assertFalse(canChoose(spring))
        assertTrue(canChoose(spring, autumn))
    }

    @Test
    fun `the key of a course is its document id - before and after it is synced`() {
        val made = MedicationEntry(id = 71L, medicationId = 5L, startDate = "2026-05-01")
        val adoptedElsewhere = made.copy(id = 4L, remoteId = 71L)
        assertEquals(71L, made.courseKey)
        assertEquals(71L, adoptedElsewhere.courseKey)
    }
}
