package ee.nano.di

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HttpLoggingLevelSourceTest {

    private val source by lazy {
        projectFile("oie/src/main/kotlin/ee/nano/di/DataModule.kt").readText()
    }

    private val code by lazy {
        source.replace(Regex("""/\*[\s\S]*?\*/"""), " ").replace(Regex("""//[^\n]*"""), " ")
    }

    private val levelAssignments by lazy {
        Regex("""\blevel\s*=(?!=)[^}]*""").findAll(code).map { it.value.replace(Regex("""\s+"""), " ").trim() }.toList()
    }

    @Test
    fun `the logging level is assigned exactly once`() {
        assertEquals(
            "Expected one `level =` assignment on the HttpLoggingInterceptor in DataModule.kt, " +
                "found: $levelAssignments. The parse is wrong or the interceptor setup changed.",
            1,
            levelAssignments.size
        )
    }

    @Test
    fun `the logging level is gated on BuildConfig DEBUG`() {
        val assignment = levelAssignments.single()
        assertTrue(
            "The HttpLoggingInterceptor level must be chosen by BuildConfig.DEBUG, got: $assignment",
            Regex("""level\s*=\s*if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*(HttpLoggingInterceptor\.)?Level\.BODY\s+else\s+(HttpLoggingInterceptor\.)?Level\.NONE""")
                .containsMatchIn(assignment)
        )
        assertTrue(
            "DataModule.kt must import the app's own BuildConfig (ee.nano.BuildConfig)",
            source.contains("import ee.nano.BuildConfig")
        )
    }

    @Test
    fun `the logging level is never an unconditional BODY`() {
        levelAssignments.forEach { line ->
            assertTrue(
                "`$line` logs every HTTP body in every build type. Release builds would write " +
                    "all Ohuseire and Open-Meteo traffic to logcat.",
                !Regex("""level\s*=\s*(HttpLoggingInterceptor\.)?Level\.BODY""").containsMatchIn(line)
            )
        }
        assertTrue(
            "setLevel(BODY) bypasses the BuildConfig.DEBUG gate",
            !Regex("""setLevel\(\s*(HttpLoggingInterceptor\.)?Level\.BODY""").containsMatchIn(code)
        )
    }

    private fun projectFile(relativePath: String): File {
        var dir = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("Could not locate the project root from ${File("").absolutePath}")
        }
        return File(dir, relativePath)
    }
}
