package ee.nano.quality

import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoCwdDependentLookupSourceTest {

    private val forbidden: List<Pair<Regex, String>> = listOf(
        Regex("""["']user\.dir["']""") to
            """val base = File(System.getProperty("user.dir") ?: ".")""",
        Regex("""getenv\(\s*"PWD"\s*\)""") to
            """val cwd = System.getenv("PWD")""",
        Regex("""\b(File|Path|FileInputStream|FileReader|FileOutputStream|FileWriter)\(\s*"(?!/)""") to
            """File("src/main/kotlin"), File("pollen/src/main/kotlin")""",
        Regex("""\b(Paths\.get|Path\.of)\(\s*"(?!/)""") to
            """Paths.get("build", "x")""",
        Regex("""\bFile\(\s*relative\w*\s*\)""") to
            """File(relativePath),""",
        Regex("""(?<!repoFile\(|repoPath\()"settings\.gradle""") to
            """while (!File(dir, "settings.gradle.kts").exists()) {""",
        Regex("""\b(fun|va[lr])\s+(\w+\.)?(repoFile|repoPath|repoRoot|projectFile|projectRoot|findRoot)\b""") to
            """private fun File.projectFile(relativePath: String): File {""",
        Regex("""generateSequence\([^)]*\)\s*\{[^}]*\bparent(File)?\b""") to
            "val root = generateSequence(start) { current ->\n    current.parentFile\n}",
        Regex("""\b(\w+)\s*=\s*\1\s*\??\.\s*parent(File)?\b""") to
            """dir = dir?.parentFile ?: error("no root")"""
    )

    private val allowed = listOf(
        """private fun sourceFile(relativePath: String): File = repoFile("pollen/${'$'}relativePath")""",
        """repoPath("pollen/src/main/kotlin/ee/nano/ui/auth/AuthScreen.kt").exists()""",
        """val outDir = repoFile("pollen").toPath().resolve("build/generated_test_baselines")""",
        """val gradle = repoFile("settings.gradle.kts").readText()""",
        """File(repoFile("pollen"), "src/x")""",
        """File("/tmp/abs")""",
        """file.parentFile?.mkdirs()""",
        """val file = app.getDatabasePath("pollen_diary.db")""",
        """File.createTempFile("x", ".csv")"""
    )

    private val exempt = setOf(
        "test/kotlin/ee/nano/testsupport/RepoFiles.kt",
        "test/kotlin/ee/nano/testsupport/RepoFilesTest.kt",
        "test/kotlin/ee/nano/testsupport/KotlinSourceTest.kt",
        "test/kotlin/ee/nano/quality/NoCwdDependentLookupSourceTest.kt"
    )

    @Test
    fun `tests resolve repository files only through repoFile`() {
        val src = repoFile("pollen/src")
        val offenders = src.listFiles().orEmpty()
            .filter { it.isDirectory && it.name.startsWith("test") }
            .flatMap { sourceSet -> sourceSet.walkTopDown().toList() }
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .filterNot { it.relativeTo(src).invariantSeparatorsPath in exempt }
            .flatMap { file ->
                val code = kotlinWithoutComments(file.readText())
                forbidden.flatMap { (regex, _) -> regex.findAll(code).toList() }
                    .map { match -> "${file.relativeTo(src).invariantSeparatorsPath}:${lineOf(code, match.range.first)}" }
            }
            .distinct()

        assertTrue("Resolve repository files with ee.nano.testsupport.repoFile instead of: $offenders", offenders.isEmpty())
    }

    @Test
    fun `each guard pattern catches its shape and lets repoFile wrappers through`() {
        val missed = forbidden.filterNot { (regex, sample) -> regex.containsMatchIn(sample) }.map { it.first.pattern }
        val flagged = allowed.filter { line -> forbidden.any { (regex, _) -> regex.containsMatchIn(line) } }

        assertEquals(emptyList<String>(), missed)
        assertEquals(emptyList<String>(), flagged)
    }

    private fun lineOf(code: String, offset: Int): Int = code.substring(0, offset).count { it == '\n' } + 1
}
