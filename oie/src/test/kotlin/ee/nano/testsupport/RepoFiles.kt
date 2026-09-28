package ee.nano.testsupport

import java.io.File

internal fun repoFile(relativePath: String): File {
    val start = File(checkNotNull(System.getProperty("user.dir"))).absoluteFile
    val root = generateSequence(start) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile }
        ?: error("No settings.gradle.kts above $start")
    val file = File(root, relativePath)
    check(file.exists()) { "$relativePath not found under $root" }
    return file
}
