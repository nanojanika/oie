package ee.nano.domain.analysis

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.DayDoses
import ee.nano.domain.model.DoseGroup
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OverlapFilterTest {

    @Test
    fun `with every course any due dose makes a medicine day`() {
        val filter = OverlapFilter()

        assertEquals(DayDoses(DoseGroup.NONE), filter.dosesOf(emptyList()))
        assertEquals(DayDoses(DoseGroup.CHOSEN), filter.dosesOf(listOf(1L)))
        assertEquals(DayDoses(DoseGroup.CHOSEN), filter.dosesOf(listOf(1L, 2L)), "nothing is another medicine")
    }

    @Test
    fun `a chosen course wins over another one due the same day and another alone is its own group`() {
        val filter = OverlapFilter(courseIds = setOf(1L, 2L))

        assertEquals(DayDoses(DoseGroup.CHOSEN), filter.dosesOf(listOf(1L)))
        assertEquals(DayDoses(DoseGroup.CHOSEN), filter.dosesOf(listOf(1L, 2L)), "two chosen courses are one group")
        assertEquals(DayDoses(DoseGroup.CHOSEN, alsoOther = true), filter.dosesOf(listOf(3L, 1L)))
        assertEquals(DayDoses(DoseGroup.OTHER_ONLY), filter.dosesOf(listOf(3L)))
        assertEquals(DayDoses(DoseGroup.NONE), filter.dosesOf(emptyList()))
    }

    @Test
    fun `a day mark alone is a symptom day only when it is ticked`() {
        assertFalse(OverlapFilter().isSymptomDay(hasShownSymptom = false, hasDayMark = true))
        assertFalse(OverlapFilter(symptomIds = setOf(1L)).isSymptomDay(hasShownSymptom = false, hasDayMark = true))
        assertTrue(OverlapFilter(symptomIds = setOf(1L, MARKED_DAY_SYMPTOM_ID)).isSymptomDay(hasShownSymptom = false, hasDayMark = true))
        assertTrue(OverlapFilter(symptomIds = setOf(1L)).isSymptomDay(hasShownSymptom = true, hasDayMark = false))
    }

    @Test
    fun `day marks are shown with every symptom or when ticked`() {
        assertTrue(OverlapFilter().showsDayMarks)
        assertFalse(OverlapFilter(symptomIds = setOf(1L)).showsDayMarks)
        assertTrue(OverlapFilter(symptomIds = setOf(MARKED_DAY_SYMPTOM_ID)).showsDayMarks)
        assertFalse(OverlapFilter(symptomIds = setOf(MARKED_DAY_SYMPTOM_ID)).showsSymptom(1L))
    }

    @Test
    fun `every pollen item ticked is no filter and none ticked shows none`() {
        assertTrue(OverlapFilter().showsEverything)
        assertTrue(OverlapFilter().showsIndicator(9999), "an item the app does not know is kept as today")
        val birch = OverlapFilter(indicatorIds = setOf(PollenIndicator.BIRCH.id))
        assertTrue(birch.showsIndicator(PollenIndicator.BIRCH.id))
        assertFalse(birch.showsIndicator(PollenIndicator.GRASS.id))
        assertTrue(PollenIndicator.entries.none { OverlapFilter(indicatorIds = emptySet()).showsIndicator(it.id) })
    }
}
