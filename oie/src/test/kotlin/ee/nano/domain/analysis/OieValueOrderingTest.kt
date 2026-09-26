package ee.nano.domain.analysis

import ee.nano.domain.enum.OieIndicator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OieValueOrderingTest {

    @Test
    fun `different counts put the most frequent first and need no hint`() {
        val values = listOf(value(OieIndicator.GRASS, 1, 5f), value(OieIndicator.BIRCH, 3, 5f))

        assertEquals(listOf(OieIndicator.BIRCH, OieIndicator.GRASS), ordered(values))
        assertFalse(hasSeverityTieBreak(values))
    }

    @Test
    fun `a tie in different bands puts the lower band first and needs the hint`() {
        val values = listOf(value(OieIndicator.GRASS, 2, 50f), value(OieIndicator.BIRCH, 2, 5f))

        assertEquals(listOf(OieIndicator.BIRCH, OieIndicator.GRASS), ordered(values))
        assertTrue(hasSeverityTieBreak(values))
    }

    @Test
    fun `lower band wins a tie even against taxonomy order`() {
        val values = listOf(value(OieIndicator.ALTERNARIA, 2, 50f), value(OieIndicator.GRASS, 2, 5f))

        assertEquals(listOf(OieIndicator.GRASS, OieIndicator.ALTERNARIA), ordered(values))
        assertTrue(hasSeverityTieBreak(values))
    }

    @Test
    fun `a tie in the same band falls back to taxonomy order and needs no hint`() {
        val values = listOf(value(OieIndicator.ALDER, 2, 3f), value(OieIndicator.BIRCH, 2, 5f))

        assertEquals(listOf(OieIndicator.BIRCH, OieIndicator.ALDER), ordered(values))
        assertFalse(hasSeverityTieBreak(values))
    }

    @Test
    fun `bands are species aware rather than raw values`() {
        val values = listOf(value(OieIndicator.GOOSEFOOT, 2, 9f), value(OieIndicator.BIRCH, 2, 9f))

        assertEquals(listOf(OieIndicator.BIRCH, OieIndicator.GOOSEFOOT), ordered(values))
        assertTrue(hasSeverityTieBreak(values))
    }

    @Test
    fun `different bands at different counts need no hint`() {
        val values = listOf(value(OieIndicator.BIRCH, 3, 5f), value(OieIndicator.GRASS, 1, 50f))

        assertFalse(hasSeverityTieBreak(values))
    }

    @Test
    fun `single and empty lists are unchanged and need no hint`() {
        val single = listOf(value(OieIndicator.BIRCH, 2, 5f))

        assertEquals(listOf(OieIndicator.BIRCH), ordered(single))
        assertFalse(hasSeverityTieBreak(single))
        assertEquals(emptyList<OieIndicator>(), ordered(emptyList()))
        assertFalse(hasSeverityTieBreak(emptyList()))
    }

    private fun ordered(values: List<OieValueSummary>): List<OieIndicator> =
        values.sortedWith(OieValueOrdering).map { it.indicator }

    private fun value(indicator: OieIndicator, count: Int, average: Float) =
        OieValueSummary(indicator = indicator, averageValue = average, totalCount = count)
}
