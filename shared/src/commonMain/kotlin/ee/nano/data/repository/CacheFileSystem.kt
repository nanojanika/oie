package ee.nano.data.repository

interface CacheFileSystem {

    fun exists(path: String): Boolean

    fun isDirectory(path: String): Boolean

    fun mkdirs(path: String): Boolean

    fun list(dir: String): List<String>

    fun writeText(path: String, text: String)

    fun readText(path: String): String

    fun rename(from: String, to: String): Boolean

    fun delete(path: String): Boolean

    fun deleteRecursively(path: String): Boolean

    fun lastModifiedMillis(path: String): Long?

    fun absolutePath(path: String): String

    companion object {
        const val ROOT = ""
    }
}

internal fun childPath(dir: String, name: String): String = if (dir == CacheFileSystem.ROOT) name else "$dir/$name"

internal fun CacheFileSystem.isFile(path: String): Boolean = exists(path) && !isDirectory(path)
