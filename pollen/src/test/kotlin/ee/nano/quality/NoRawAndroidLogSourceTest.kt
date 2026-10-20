package ee.nano.quality

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NoRawAndroidLogSourceTest {

    private val forbidden = listOf(
        Regex("""import\s+android\.util\.(Log\b|\*)"""),
        Regex("""android\.util\.Log\."""),
        Regex("""(?<![\w.])Log\.(d|v|i|w|e|wtf|println)\("""),
        Regex("""\.printStackTrace\("""),
        Regex("""(?<![\w.])println\("""),
        Regex("""System\.(out|err)\.""")
    )

    @Test
    fun `only AppLog writes to android util Log`() {
        val root = repoFile("pollen/src")
        val offenders = root.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") && it.name != "AppLog.kt" }
            .filter { file -> file.relativeTo(root).path.substringBefore(File.separatorChar).let { it != "test" && it != "androidTest" } }
            .filter { file ->
                val code = file.readText()
                    .replace(Regex("""/\*[\s\S]*?\*/"""), " ")
                    .replace(Regex("""(?<![:"])//[^\n]*"""), " ")
                forbidden.any { it.containsMatchIn(code) }
            }
            .map { it.relativeTo(root).path }
            .toList()

        assertTrue("Log through ee.nano.util.AppLog instead of android.util.Log in: $offenders", offenders.isEmpty())
    }
}
