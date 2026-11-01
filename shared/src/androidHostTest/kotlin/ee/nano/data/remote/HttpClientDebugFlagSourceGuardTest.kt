package ee.nano.data.remote

import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HttpClientDebugFlagSourceGuardTest {

    @Test
    fun `the app's client is built with the build's debug flag`() {
        val code = kotlinWithoutComments(repoFile("shared/src/commonMain/kotlin/ee/nano/di/metro/DataBindings.kt").readText())

        val calls = Regex("""buildHttpClient\(((?:[^()]|\([^()]*\))*)\)""").findAll(code).toList()
        assertEquals(1, calls.size, "buildHttpClient( calls in DataBindings.kt")
        val arguments = calls.single().groupValues[1]
        assertTrue(
            Regex("""(^|,)\s*(debug\s*=\s*)?[^,]*\.debug\s*$""").containsMatchIn(arguments),
            "the debug argument reads a BuildFlags value: ($arguments)"
        )
        assertFalse(Regex("""\b(true|false)\b""").containsMatchIn(arguments), "no literal debug flag: ($arguments)")
        assertTrue("import ee.nano.app.BuildFlags" in code)
        assertTrue(
            Regex("""@SingleIn\(AppScope::class\)\s*fun\s+\w+\([^)]*\)\s*:\s*HttpClient\s*=\s*buildHttpClient\(""").containsMatchIn(code),
            "a scoped provider of the graph builds the client"
        )
    }
}
