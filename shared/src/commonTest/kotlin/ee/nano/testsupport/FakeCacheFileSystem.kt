package ee.nano.testsupport

import ee.nano.data.repository.CacheFileSystem
import kotlinx.io.IOException

class FakeCacheFileSystem(
    private val nowMillis: () -> Long = { 0L },
    private val rootPath: String = "/cache",
) : CacheFileSystem {

    private val directories = mutableSetOf<String>()
    private val files = mutableMapOf<String, ByteArray>()
    private val modified = mutableMapOf<String, Long>()

    fun readBytes(path: String): ByteArray? = files[path]?.copyOf()

    fun setLastModified(path: String, millis: Long) {
        if (exists(path)) modified[path] = millis
    }

    override fun exists(path: String): Boolean = isRoot(path) || path in directories || path in files

    override fun isDirectory(path: String): Boolean = isRoot(path) || path in directories

    override fun mkdirs(path: String): Boolean {
        if (isDirectory(path) || path in files) return false
        val parent = parentOf(path)
        if (!isDirectory(parent) && !mkdirs(parent)) return false
        directories += path
        stamp(path)
        stamp(parent)
        return true
    }

    override fun list(dir: String): List<String> {
        if (!isDirectory(dir)) return emptyList()
        return (directories + files.keys).filter { parentOf(it) == dir }.map { it.substringAfterLast('/') }.sorted()
    }

    override fun writeText(path: String, text: String) {
        if (isDirectory(path)) throw IOException("$path is a directory")
        val parent = parentOf(path)
        if (!isDirectory(parent)) mkdirs(parent)
        if (!isDirectory(parent)) throw IOException("$parent is not a directory")
        files[path] = text.encodeToByteArray()
        stamp(path)
        stamp(parent)
    }

    override fun readText(path: String): String = files[path]?.decodeToString() ?: throw IOException("$path is not a file")

    override fun rename(from: String, to: String): Boolean {
        if (!exists(from) || isRoot(from) || isRoot(to) || !isDirectory(parentOf(to))) return false
        if (from == to) return true
        if (from in files) {
            if (isDirectory(to)) return false
            files[to] = files.remove(from)!!
            modified[to] = modified.remove(from) ?: nowMillis()
        } else {
            if (to in files || list(to).isNotEmpty() || to.startsWith("$from/")) return false
            directories -= to
            val prefix = "$from/"
            val moved = directories.filter { it == from || it.startsWith(prefix) } + files.keys.filter { it.startsWith(prefix) }
            moved.forEach { old ->
                val new = to + old.removePrefix(from)
                if (old in directories) {
                    directories -= old
                    directories += new
                } else {
                    files[new] = files.remove(old)!!
                }
                modified.remove(old)?.let { modified[new] = it }
            }
        }
        stamp(parentOf(from))
        stamp(parentOf(to))
        return true
    }

    override fun delete(path: String): Boolean {
        if (isRoot(path)) return false
        if (path in files) {
            files.remove(path)
        } else if (path in directories) {
            if (list(path).isNotEmpty()) return false
            directories -= path
        } else {
            return false
        }
        modified.remove(path)
        stamp(parentOf(path))
        return true
    }

    override fun deleteRecursively(path: String): Boolean {
        if (isRoot(path)) return false
        if (!exists(path)) return true
        val prefix = "$path/"
        directories.removeAll { it == path || it.startsWith(prefix) }
        files.keys.removeAll { it == path || it.startsWith(prefix) }
        modified.keys.removeAll { it == path || it.startsWith(prefix) }
        stamp(parentOf(path))
        return true
    }

    override fun lastModifiedMillis(path: String): Long? = if (exists(path)) modified[path] ?: 0L else null

    override fun absolutePath(path: String): String = if (isRoot(path)) rootPath else "$rootPath/$path"

    private fun isRoot(path: String): Boolean = path == CacheFileSystem.ROOT

    private fun parentOf(path: String): String = path.substringBeforeLast('/', CacheFileSystem.ROOT)

    private fun stamp(path: String) {
        modified[path] = nowMillis()
    }
}
