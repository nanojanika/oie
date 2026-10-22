package ee.nano.data.repository

import java.io.File

class JvmCacheFileSystem(private val root: File) : CacheFileSystem {

    private fun file(path: String): File = if (path == CacheFileSystem.ROOT) root else File(root, path)

    override fun exists(path: String): Boolean = file(path).exists()

    override fun isDirectory(path: String): Boolean = file(path).isDirectory

    override fun mkdirs(path: String): Boolean = file(path).mkdirs()

    override fun list(dir: String): List<String> = file(dir).list()?.toList().orEmpty()

    override fun writeText(path: String, text: String) {
        val target = file(path)
        target.parentFile?.mkdirs()
        target.outputStream().use { stream ->
            val writer = stream.writer(Charsets.UTF_8)
            writer.write(text)
            writer.flush()
        }
    }

    override fun readText(path: String): String = file(path).readText(Charsets.UTF_8)

    override fun rename(from: String, to: String): Boolean = file(from).renameTo(file(to))

    override fun delete(path: String): Boolean = file(path).delete()

    override fun deleteRecursively(path: String): Boolean = file(path).deleteRecursively()

    override fun lastModifiedMillis(path: String): Long? = file(path).takeIf { it.exists() }?.lastModified()

    override fun absolutePath(path: String): String = file(path).absolutePath
}
