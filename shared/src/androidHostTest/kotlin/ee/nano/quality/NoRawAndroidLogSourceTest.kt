package ee.nano.quality

import org.junit.Assert.assertTrue
import org.junit.Test

class NoRawAndroidLogSourceTest {

    private val forbidden = listOf(
        Regex("""import\s+android\.util\.(Log\b|\*)"""),
        Regex("""android\.util\.Log\."""),
        Regex("""(?<![\w.])Log\.(d|v|i|w|e|wtf|println)\("""),
        Regex("""\.printStackTrace\("""),
        Regex("""(?<![\w.])println\("""),
        Regex("""System\.(out|err)\."""),
        Regex("""(?<![\w.])NSLog\(""")
    )

    private val appLogFiles = setOf("AppLog.kt", "AndroidLogSink.kt", "IosLogSink.kt")

    @Test
    fun `only AppLog writes to android util Log`() {
        val offenders = productionSources(setOf("kt", "java"))
            .filter { it.name !in appLogFiles }
            .filter { file ->
                val code = file.readText()
                    .replace(Regex("""/\*[\s\S]*?\*/"""), " ")
                    .replace(Regex("""(?<![:"])//[^\n]*"""), " ")
                forbidden.any { it.containsMatchIn(code) }
            }
            .map { it.path }

        assertTrue("Log through ee.nano.util.AppLog instead of android.util.Log in: $offenders", offenders.isEmpty())
    }
}
