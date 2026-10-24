package ee.nano.quality

import org.junit.Assert.assertTrue
import org.junit.Test

class NoClockRecordIdSourceTest {

    @Test
    fun `no non-test source makes a record id from the clock`() {
        val sources = productionSources()
        val known = "shared/src/commonMain/kotlin/ee/nano/domain/sync/RemoteWriteRouter.kt"
        assertTrue("The scan of the production source sets missed $known", known in sources.map { it.path })

        val clockId = Regex("""\bid\s*=\s*(System\.(currentTimeMillis|nanoTime)\(\)|Instant\.now\(\)|now\b)""")
        val offenders = sources.flatMap { file ->
            file.file.readLines().mapIndexedNotNull { i, line ->
                if (!line.trimStart().startsWith("//") && clockId.containsMatchIn(line)) "${file.path}:${i + 1}: ${line.trim()}" else null
            }
        }

        assertTrue("Use newRecordId() for a record id:\n${offenders.joinToString("\n")}", offenders.isEmpty())
    }
}
