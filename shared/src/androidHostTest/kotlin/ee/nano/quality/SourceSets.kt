package ee.nano.quality

import ee.nano.testsupport.repoFile
import java.io.File

internal val SOURCE_MODULES = listOf("shared", "androidApp")

internal fun isTestSourceSet(name: String): Boolean =
    name.startsWith("test") || name.startsWith("androidTest") || name.endsWith("Test")

internal fun isDeviceTestSourceSet(name: String): Boolean =
    name.startsWith("androidTest") || name == "androidDeviceTest" || name == "androidInstrumentedTest" || name.startsWith("ios")

internal val repoRootDir: File get() = checkNotNull(repoFile("settings.gradle.kts").absoluteFile.parentFile)

internal class RepoSource(val file: File, val path: String) {
    val sourceSet: String get() = path.split('/')[2]

    val packagePath: String get() = path.substringAfter("/kotlin/ee/nano/", path)

    val name: String get() = file.name

    fun readText(): String = file.readText()

    override fun toString(): String = path
}

internal fun sourceSetDirs(tests: Boolean): List<File> =
    SOURCE_MODULES.flatMap { module ->
        repoFile("$module/src").listFiles().orEmpty().filter { it.isDirectory && isTestSourceSet(it.name) == tests }
    }.sortedBy { it.path }

internal fun sourcesIn(sets: List<File>, extensions: Set<String> = setOf("kt")): List<RepoSource> {
    val root = repoRootDir
    return sets.flatMap { set -> set.walkTopDown().filter { it.isFile && it.extension in extensions }.toList() }
        .map { RepoSource(it, it.absoluteFile.relativeTo(root).invariantSeparatorsPath) }
        .sortedBy { it.path }
}

internal fun productionSources(extensions: Set<String> = setOf("kt")): List<RepoSource> = sourcesIn(sourceSetDirs(tests = false), extensions)

internal fun testSources(extensions: Set<String> = setOf("kt")): List<RepoSource> = sourcesIn(sourceSetDirs(tests = true), extensions)

internal fun productionSourcesUnder(dir: String): List<RepoSource> = productionSources().filter { it.packagePath.startsWith("$dir/") }
