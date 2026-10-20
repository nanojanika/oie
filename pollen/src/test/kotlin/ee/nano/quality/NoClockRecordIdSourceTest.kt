package ee.nano.quality

import ee.nano.testsupport.repoFile
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NoClockRecordIdSourceTest {

    @Test
    fun `no non-test source makes a record id from the clock`() {
        val root = repoFile("pollen/src")
        val sources = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file -> file.relativeTo(root).path.substringBefore(File.separatorChar).let { !it.startsWith("test") && !it.startsWith("androidTest") } }
            .toList()
        val known = File(root, "main/kotlin/ee/nano/domain/sync/RemoteWriteRouter.kt")
        assertTrue("The scan of $root missed $known", known in sources)

        val clockId = Regex("""\bid\s*=\s*(System\.(currentTimeMillis|nanoTime)\(\)|Instant\.now\(\)|now\b)""")
        val offenders = sources.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line ->
                if (!line.trimStart().startsWith("//") && clockId.containsMatchIn(line)) "${file.relativeTo(root).path}:${i + 1}: ${line.trim()}" else null
            }
        }

        assertTrue("Use newRecordId() for a record id:\n${offenders.joinToString("\n")}", offenders.isEmpty())
    }
}
