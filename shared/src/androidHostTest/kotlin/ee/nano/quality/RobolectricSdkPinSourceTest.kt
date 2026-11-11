package ee.nano.quality

import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RobolectricSdkPinSourceTest {

    @Test
    fun `the target pin is the app's targetSdk`() {
        val build = kotlinWithoutComments(repoFile("androidApp/build.gradle.kts").readText())
        val targetSdk = Regex("""\btargetSdk\s*=\s*(\d+)""").find(build)?.groupValues?.get(1)?.toInt()
        assertEquals(targetSdk, RobolectricSdk.TARGET)

        val copies = sourcesIn(sourceSetDirs(tests = true).filterNot { isDeviceTestSourceSet(it.name) })
            .filter { it.name == "RobolectricSdk.kt" }
            .associate { it.path to TARGET_VALUE.find(kotlinWithoutComments(it.readText()))?.groupValues?.get(1)?.toInt() }
        assertEquals(
            setOf(
                "androidApp/src/test/kotlin/ee/nano/testsupport/RobolectricSdk.kt",
                "shared/src/androidHostTest/kotlin/ee/nano/testsupport/RobolectricSdk.kt",
            ),
            copies.keys,
        )
        copies.forEach { (path, value) -> assertEquals("$path pins TARGET = $value", targetSdk, value) }
    }

    @Test
    fun `every robolectric test file pins the target sdk`() {
        val root = "the JVM test source sets"
        val sources = sourcesIn(sourceSetDirs(tests = true).filterNot { isDeviceTestSourceSet(it.name) })
            .filter { it.name != "RobolectricSdk.kt" && it.name != "RobolectricSdkPinSourceTest.kt" }
            .associateWith { kotlinWithoutComments(it.readText()) }
        val pins = sources.mapValues { (_, code) -> SDK_PIN.findAll(code).map { m -> m.groupValues[1].ifEmpty { m.groupValues[2] }.trim() }.toList() }
            .filterValues { it.isNotEmpty() }
        val runners = sources.filterValues { ROBOLECTRIC_RUNNER.containsMatchIn(it) }.keys
        assertTrue("Found no Robolectric test under $root", runners.isNotEmpty())

        val unpinned = (runners - pins.keys).map { it.path }
        assertTrue("A Robolectric test runs without @Config(sdk = [RobolectricSdk.TARGET]): $unpinned", unpinned.isEmpty())

        val offenders = pins.flatMap { (file, values) ->
            values.filterNot { it == TARGET_PIN || (file.name == "BackupRulesTest.kt" && it in BACKUP_RULES_LEVELS) }
                .map { "${file.path}: sdk = [$it]" }
        }
        assertTrue("Pin Robolectric tests with sdk = [$TARGET_PIN]: $offenders", offenders.isEmpty())
    }

    private companion object {
        const val TARGET_PIN = "RobolectricSdk.TARGET"
        val SDK_PIN = Regex("""\bsdk\s*=\s*(?:\[([^\]]*)\]|intArrayOf\(([^)]*)\))""")
        val ROBOLECTRIC_RUNNER = Regex("""@RunWith\(\s*RobolectricTestRunner::class""")
        val TARGET_VALUE = Regex("""\bconst\s+val\s+TARGET\s*=\s*(\d+)""")
        val BACKUP_RULES_LEVELS = setOf("24, 26, 27", "28, RobolectricSdk.TARGET")
    }
}
