package ee.nano.di.metro

import ee.nano.data.local.NoBackupDirectory
import ee.nano.data.local.iosNoBackupDirectory

internal actual fun platformNoBackupDirectory(context: PlatformContext): NoBackupDirectory = iosNoBackupDirectory()
