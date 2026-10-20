package ee.nano.sync

import ee.nano.testsupport.AppLogRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RestoredQueueCheckTest {

    @get:Rule
    val dir = TemporaryFolder()

    @get:Rule
    val appLog = AppLogRule()

    private val marker get() = File(dir.root, "checked")

    private fun check(file: File = marker) = RestoredQueueCheck({ file }, { INSTALLED })

    @Test
    fun `only rows stamped before the install are checked, until none is left queued`() {
        val check = check()

        check.onQueueRead(listOf(INSTALLED - 1, INSTALLED + 1))
        assertTrue(check.needsCheck(INSTALLED - 1))
        assertFalse("written on this install", check.needsCheck(INSTALLED))
        assertFalse(marker.exists())

        check.onQueueRead(listOf(INSTALLED + 1))
        assertTrue("no restored row left", marker.exists())
        assertFalse(check.needsCheck(INSTALLED - 1))
    }

    @Test
    fun `the check survives a restart until the marker is written`() {
        check().onQueueRead(listOf(INSTALLED - 1))

        assertTrue("a new process still checks the restored row", check().needsCheck(INSTALLED - 1))
    }

    @Test
    fun `a marked install checks nothing`() {
        marker.createNewFile()

        assertFalse(check().needsCheck(INSTALLED - 1))
    }

    @Test
    fun `a marker that cannot be written is logged and leaves the check open`() {
        val blocked = File(dir.root, "file-not-dir").apply { writeText("") }
        val check = check(File(blocked, "checked"))

        check.onQueueRead(emptyList())

        assertEquals(1, appLog.count("RestoredQueueCheck") { it.startsWith("restore check marker not written") })
        assertTrue(check.needsCheck(INSTALLED - 1))
    }

    private companion object {
        const val INSTALLED = 5_000L
    }
}
