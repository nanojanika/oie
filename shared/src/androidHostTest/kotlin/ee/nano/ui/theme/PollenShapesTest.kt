package ee.nano.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class PollenShapesTest {

    @Test
    fun `the theme has two corner radii, 8 dp for small parts and 12 dp for cards, sheets and dialogs`() {
        val small = RoundedCornerShape(8.dp)
        val medium = RoundedCornerShape(12.dp)
        assertEquals(8.dp, SmallCornerRadius)
        assertEquals(small, PollenShapes.extraSmall)
        assertEquals(small, PollenShapes.small)
        assertEquals(medium, PollenShapes.medium)
        assertEquals(medium, PollenShapes.large)
        assertEquals(medium, PollenShapes.extraLarge)
    }
}
