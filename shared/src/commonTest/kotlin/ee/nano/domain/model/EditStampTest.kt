package ee.nano.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals

class EditStampTest {

    @Test
    fun `an edit is stamped with this device's time and never older than the version it was made from`() {
        assertEquals(1_000L, editStampAfter(now = 1_000L, seen = 0L))
        assertEquals(1_000L, editStampAfter(now = 1_000L, seen = 999L))
        assertEquals(1_000L, editStampAfter(now = 1_000L, seen = 1_000L))
        assertEquals(1_001L, editStampAfter(now = 999L, seen = 1_000L))
        assertEquals(9_001L, editStampAfter(now = 1_000L, seen = 9_000L), "the other device's clock runs ahead")
        assertEquals(Long.MAX_VALUE, editStampAfter(now = 1_000L, seen = Long.MAX_VALUE))
    }
}
