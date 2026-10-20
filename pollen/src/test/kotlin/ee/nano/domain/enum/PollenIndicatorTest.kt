package ee.nano.domain.enum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PollenIndicatorTest {

    @Test
    fun `grass indicator uses grain icon`() {
        assertEquals("🌾", PollenIndicator.GRASS.icon)
    }

    @Test
    fun `measured pollen catalog preserves all ohuseire indicator ids`() {
        assertEquals(44, PollenIndicator.ALTERNARIA.id)
        assertEquals(47, PollenIndicator.JUNIPER.id)
        assertEquals(48, PollenIndicator.BIRCH.id)
        assertEquals(49, PollenIndicator.GRASS.id)
        assertEquals(51, PollenIndicator.ALDER.id)
        assertEquals(57, PollenIndicator.MUGWORT.id)
        assertEquals(59, PollenIndicator.HAZEL.id)
        assertEquals(62, PollenIndicator.GOOSEFOOT.id)
    }

    @Test
    fun `hidden forecast species are not added to measured catalog`() {
        assertNull(PollenIndicator.entries.firstOrNull { it.name == "RAGWEED" })
        assertNull(PollenIndicator.entries.firstOrNull { it.name == "OLIVE" })
    }
}
