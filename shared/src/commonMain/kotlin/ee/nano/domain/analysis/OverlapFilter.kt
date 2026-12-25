package ee.nano.domain.analysis

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.DayDoses
import ee.nano.domain.model.DoseGroup
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID

data class OverlapFilter(
    val symptomIds: Set<Long> = emptySet(),
    val courseIds: Set<Long> = emptySet(),
    val indicatorIds: Set<Int> = EVERY_INDICATOR
) {
    val everySymptom: Boolean get() = symptomIds.isEmpty()
    val everyCourse: Boolean get() = courseIds.isEmpty()
    val everyIndicator: Boolean get() = indicatorIds.containsAll(EVERY_INDICATOR)
    val showsEverything: Boolean get() = everySymptom && everyCourse && everyIndicator

    val showsDayMarks: Boolean get() = everySymptom || dayMarkIsSymptom
    val showsSymptoms: Boolean get() = everySymptom || symptomIds.any { it != MARKED_DAY_SYMPTOM_ID }
    private val dayMarkIsSymptom: Boolean get() = MARKED_DAY_SYMPTOM_ID in symptomIds

    fun showsSymptom(symptomId: Long): Boolean = everySymptom || symptomId in symptomIds

    fun showsIndicator(indicatorId: Int): Boolean = everyIndicator || indicatorId in indicatorIds

    fun isSymptomDay(hasShownSymptom: Boolean, hasDayMark: Boolean): Boolean = hasShownSymptom || (hasDayMark && dayMarkIsSymptom)

    fun dosesOf(dueCourseIds: Collection<Long>): DayDoses {
        val (chosen, other) = dueCourseIds.partition { everyCourse || it in courseIds }
        return when {
            chosen.isNotEmpty() -> DayDoses(DoseGroup.CHOSEN, alsoOther = other.isNotEmpty())
            other.isNotEmpty() -> DayDoses(DoseGroup.OTHER_ONLY)
            else -> DayDoses(DoseGroup.NONE)
        }
    }

    companion object {
        val EVERY_INDICATOR: Set<Int> = PollenIndicator.entries.mapTo(LinkedHashSet()) { it.id }
    }
}
