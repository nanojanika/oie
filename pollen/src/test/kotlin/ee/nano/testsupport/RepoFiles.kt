package ee.nano.testsupport

import java.io.File

internal fun repoFile(relativePath: String): File {
    val file = repoPath(relativePath)
    check(file.exists()) { "$relativePath not found under ${repoRoot.getOrThrow()}" }
    return file
}

internal fun repoPath(relativePath: String): File = File(repoRoot.getOrThrow(), relativePath)

internal fun findRepoRoot(starts: List<File>): File? =
    starts.firstNotNullOfOrNull { start -> generateSequence(start.absoluteFile) { it.parentFile }.firstOrNull(::isRepoRoot) }

private object RepoFilesAnchor

private val repoRoot: Result<File> by lazy {
    val classesDir = runCatching {
        RepoFilesAnchor::class.java.protectionDomain?.codeSource?.location?.toURI()?.let(::File)
    }
    val workingDir = System.getProperty("user.dir")?.let(::File)
    val starts = listOfNotNull(classesDir.getOrNull(), workingDir)
    findRepoRoot(starts)?.let { Result.success(it) }
        ?: Result.failure(
            IllegalStateException(
                "No repository root (settings.gradle.kts + $MODULE_TEST_SOURCES) above any of $starts" +
                    (classesDir.exceptionOrNull()?.let { "; class location unreadable: $it" } ?: "")
            )
        )
}

private const val MODULE_TEST_SOURCES = "pollen/src/test"

private fun isRepoRoot(dir: File): Boolean =
    File(dir, "settings.gradle.kts").isFile && File(dir, MODULE_TEST_SOURCES).isDirectory
