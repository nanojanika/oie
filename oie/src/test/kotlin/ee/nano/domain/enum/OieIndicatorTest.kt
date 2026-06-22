package ee.nano.domain.enum

import org.junit.Assert.assertEquals
import org.junit.Test

class OieIndicatorTest {

    @Test
    fun `grass indicator uses grain icon`() {
        assertEquals("🌾", OieIndicator.GRASS.icon)
    }
}
