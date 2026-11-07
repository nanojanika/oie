package ee.nano.di.metro

import ee.nano.data.local.NoBackupDirectory

internal expect fun platformNoBackupDirectory(context: PlatformContext): NoBackupDirectory
