package ee.nano.sync

import ee.nano.testsupport.recordingAppLog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RestoredQueueCheckTest {
    @Test
    fun `only rows stamped before the install are checked until none remain`() {
        var marked = false
        val check = RestoredQueueCheck({ marked }, { marked = true }, { INSTALLED })

        check.onQueueRead(listOf(INSTALLED - 1, INSTALLED + 1))
        assertTrue(check.needsCheck(INSTALLED - 1))
        assertFalse(check.needsCheck(INSTALLED))
        assertFalse(marked)

        check.onQueueRead(listOf(INSTALLED + 1))
        assertTrue(marked)
        assertFalse(check.needsCheck(INSTALLED - 1))
    }

    @Test
    fun `a marked install checks nothing`() {
        val check = RestoredQueueCheck({ true }, {}, { INSTALLED })

        assertFalse(check.needsCheck(INSTALLED - 1))
    }

    @Test
    fun `a marker write failure is logged and leaves the check open`() = recordingAppLog { lines ->
        val check = RestoredQueueCheck({ false }, { error("blocked") }, { INSTALLED })

        check.onQueueRead(emptyList())

        assertEquals(1, lines.count { it.tag == "RestoredQueueCheck" && it.message == "restore check marker not written" })
        assertTrue(check.needsCheck(INSTALLED - 1))
    }

    private companion object {
        const val INSTALLED = 5_000L
    }
}
