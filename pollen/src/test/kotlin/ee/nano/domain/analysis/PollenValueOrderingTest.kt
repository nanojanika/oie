package ee.nano.domain.analysis

import ee.nano.domain.enum.PollenIndicator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PollenValueOrderingTest {

    @Test
    fun `different counts put the most frequent first and need no hint`() {
        val values = listOf(value(PollenIndicator.GRASS, 1, 5f), value(PollenIndicator.BIRCH, 3, 5f))

        assertEquals(listOf(PollenIndicator.BIRCH, PollenIndicator.GRASS), ordered(values))
        assertFalse(hasSeverityTieBreak(values))
    }

    @Test
    fun `a tie in different bands puts the lower band first and needs the hint`() {
        val values = listOf(value(PollenIndicator.GRASS, 2, 50f), value(PollenIndicator.BIRCH, 2, 5f))

        assertEquals(listOf(PollenIndicator.BIRCH, PollenIndicator.GRASS), ordered(values))
        assertTrue(hasSeverityTieBreak(values))
    }

    @Test
    fun `lower band wins a tie even against taxonomy order`() {
        val values = listOf(value(PollenIndicator.ALTERNARIA, 2, 50f), value(PollenIndicator.GRASS, 2, 5f))

        assertEquals(listOf(PollenIndicator.GRASS, PollenIndicator.ALTERNARIA), ordered(values))
        assertTrue(hasSeverityTieBreak(values))
    }

    @Test
    fun `a tie in the same band falls back to taxonomy order and needs no hint`() {
        val values = listOf(value(PollenIndicator.ALDER, 2, 3f), value(PollenIndicator.BIRCH, 2, 5f))

        assertEquals(listOf(PollenIndicator.BIRCH, PollenIndicator.ALDER), ordered(values))
        assertFalse(hasSeverityTieBreak(values))
    }

    @Test
    fun `bands are species aware rather than raw values`() {
        val values = listOf(value(PollenIndicator.GOOSEFOOT, 2, 9f), value(PollenIndicator.BIRCH, 2, 9f))

        assertEquals(listOf(PollenIndicator.BIRCH, PollenIndicator.GOOSEFOOT), ordered(values))
        assertTrue(hasSeverityTieBreak(values))
    }

    @Test
    fun `different bands at different counts need no hint`() {
        val values = listOf(value(PollenIndicator.BIRCH, 3, 5f), value(PollenIndicator.GRASS, 1, 50f))

        assertFalse(hasSeverityTieBreak(values))
    }

    @Test
    fun `single and empty lists are unchanged and need no hint`() {
        val single = listOf(value(PollenIndicator.BIRCH, 2, 5f))

        assertEquals(listOf(PollenIndicator.BIRCH), ordered(single))
        assertFalse(hasSeverityTieBreak(single))
        assertEquals(emptyList<PollenIndicator>(), ordered(emptyList()))
        assertFalse(hasSeverityTieBreak(emptyList()))
    }

    private fun ordered(values: List<PollenValueSummary>): List<PollenIndicator> =
        values.sortedWith(PollenValueOrdering).map { it.indicator }

    private fun value(indicator: PollenIndicator, count: Int, average: Float) =
        PollenValueSummary(indicator = indicator, averageValue = average, totalCount = count)
}
