package ee.nano.util

import kotlin.test.Test
import kotlin.test.assertEquals

class NsLogFormatTest {
    @Test
    fun `every percent sign is doubled and nothing else changes`() {
        assertEquals("W/Sync: 100%% done, %%@ %%s %%d", nsLogFormatLiteral("W/Sync: 100% done, %@ %s %d"))
        assertEquals("plain line", nsLogFormatLiteral("plain line"))
        assertEquals("%%%%", nsLogFormatLiteral("%%"))
    }
}
