package ee.nano.data.local

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

internal actual fun writeFileAtomically(path: String, bytes: ByteArray) {
    val file = File(path)
    val tmp = File(file.parentFile, file.name + ".tmp")
    try {
        FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.fd.sync()
        }
        if (!tmp.renameTo(file)) throw IOException("$path could not be renamed into place")
    } finally {
        if (tmp.exists()) tmp.delete()
    }
}
