package ee.nano.testsupport

import ee.nano.sync.RestoredQueueCheck
import java.io.File
import java.nio.file.Files

internal fun closedRestoreCheck(): RestoredQueueCheck {
    val marker = File.createTempFile("restore-checked", null).apply { deleteOnExit() }
    return RestoredQueueCheck({ marker }, { Long.MAX_VALUE })
}

internal fun openRestoreCheck(
    installedAt: Long,
    dir: File = Files.createTempDirectory("no_backup").toFile().apply { deleteOnExit() }
): RestoredQueueCheck = RestoredQueueCheck({ File(dir, "checked") }, { installedAt })
