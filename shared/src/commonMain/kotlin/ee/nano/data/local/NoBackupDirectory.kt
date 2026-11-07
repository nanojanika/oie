package ee.nano.data.local

class NoBackupDirectory(val path: String) {
    fun file(name: String): String = "$path/$name"
}

internal expect fun writeFileAtomically(path: String, bytes: ByteArray)
