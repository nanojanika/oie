package ee.nano.domain.enum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OieIndicatorTest {

    @Test
    fun `grass indicator uses grain icon`() {
        assertEquals("🌾", OieIndicator.GRASS.icon)
    }

    @Test
    fun `measured pollen catalog preserves all ohuseire indicator ids`() {
        assertEquals(44, OieIndicator.ALTERNARIA.id)
        assertEquals(47, OieIndicator.JUNIPER.id)
        assertEquals(48, OieIndicator.BIRCH.id)
        assertEquals(49, OieIndicator.GRASS.id)
        assertEquals(51, OieIndicator.ALDER.id)
        assertEquals(57, OieIndicator.MUGWORT.id)
        assertEquals(59, OieIndicator.HAZEL.id)
        assertEquals(62, OieIndicator.GOOSEFOOT.id)
    }

    @Test
    fun `hidden forecast species are not added to measured catalog`() {
        assertNull(OieIndicator.entries.firstOrNull { it.name == "RAGWEED" })
        assertNull(OieIndicator.entries.firstOrNull { it.name == "OLIVE" })
    }
}
