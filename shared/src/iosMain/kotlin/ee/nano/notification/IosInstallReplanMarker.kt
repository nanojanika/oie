package ee.nano.notification

import platform.Foundation.NSFileManager

class IosInstallReplanMarker(directory: String) : InstallReplanMarker {

    private val path = "$directory/${InstallReplanMarker.FILE_NAME}"

    override fun isDone(): Boolean = NSFileManager.defaultManager.fileExistsAtPath(path)

    override fun markDone() {
        NSFileManager.defaultManager.createFileAtPath(path, contents = null, attributes = null)
    }
}
