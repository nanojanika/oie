package ee.nano.util

import platform.Foundation.NSTemporaryDirectory

internal fun temporaryDirectoryPath(): String = NSTemporaryDirectory().trimEnd('/')

internal fun iosShareRootPath(): String = temporaryDirectoryPath() + "/share"
