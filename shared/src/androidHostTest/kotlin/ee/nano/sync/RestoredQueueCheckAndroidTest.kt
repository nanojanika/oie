package ee.nano.sync

import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RestoredQueueCheckAndroidTest {

    @get:Rule
    val dir = TemporaryFolder()

    private val marker get() = File(dir.root, "checked")

    private fun check(file: File = marker) = RestoredQueueCheck(file::exists, { file.createNewFile() }, { INSTALLED })

    @Test
    fun `the check survives a restart until the marker is written`() {
        check().onQueueRead(listOf(INSTALLED - 1))

        assertTrue("a new process still checks the restored row", check().needsCheck(INSTALLED - 1))
    }

    private companion object {
        const val INSTALLED = 5_000L
    }
}
