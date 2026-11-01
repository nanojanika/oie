package ee.nano.di.metro

import ee.nano.data.local.NoBackupDirectory

internal actual fun platformNoBackupDirectory(context: PlatformContext): NoBackupDirectory =
    NoBackupDirectory(context.applicationContext.noBackupFilesDir.absolutePath)
