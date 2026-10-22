package ee.nano.notification

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

class IosInstallReplanMarker(directory: String = cachesDirectory()) : InstallReplanMarker {

    private val path = "$directory/${InstallReplanMarker.FILE_NAME}"

    override fun isDone(): Boolean = NSFileManager.defaultManager.fileExistsAtPath(path)

    override fun markDone() {
        NSFileManager.defaultManager.createFileAtPath(path, contents = null, attributes = null)
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun cachesDirectory(): String {
    val cachesDirectory = NSFileManager.defaultManager.URLForDirectory(
        directory = NSCachesDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )
    return requireNotNull(cachesDirectory?.path) { "no Caches directory" }
}
