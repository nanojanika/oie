package ee.nano.app

import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class SuccessorInstallSourceTest {

    private val build by lazy { kotlinWithoutComments(repoFile("androidApp/build.gradle.kts").readText()) }

    @Test
    fun `the release versionCode is above pollen's, so installRelease upgrades pollen and pollen cannot come back`() {
        val versionCode = Regex("""\bversionCode\s*=\s*(\S+)""").findAll(build).map { it.groupValues[1] }.toList()
        assertEquals("exactly one versionCode in androidApp/build.gradle.kts", 1, versionCode.size)
        assertTrue("versionCode is not a number literal: ${versionCode.single()}", versionCode.single().all(Char::isDigit))
        assertTrue(
            "versionCode ${versionCode.single()} must be above pollen's $POLLEN_VERSION_CODE",
            versionCode.single().toInt() > POLLEN_VERSION_CODE
        )
        assertTrue("versionCode sits in defaultConfig", block("defaultConfig").contains(Regex("""\bversionCode\s*=""")))
        val versionName = Regex("""\bversionName\s*=\s*"([^"]*)"""").findAll(build).map { it.groupValues[1] }.toList()
        assertEquals("exactly one versionName", 1, versionName.size)
        assertNotEquals("versionName must not be pollen's", POLLEN_VERSION_NAME, versionName.single())
        listOf("versionCode.set(", "versionName.set(", "applicationId.set(", "android.injected.version").forEach {
            assertFalse("a variant or injected override ($it) could undo the successor values", build.contains(it))
        }
    }

    @Test
    fun `the release build keeps pollen's application id and debug-key signing, only debug has a suffix`() {
        assertEquals(
            "applicationId must stay pollen's",
            listOf(POLLEN_APPLICATION_ID),
            Regex("""\bapplicationId\s*=\s*"([^"]*)"""").findAll(build).map { it.groupValues[1] }.toList()
        )
        val debug = block("debug")
        val release = block("release")
        assertTrue("the debug build has the .kmp suffix (it sits next to pollen's)", debug.contains(Regex("""\bapplicationIdSuffix\s*=\s*"\.kmp"""")))
        val setsSuffix = Regex("""\bapplicationIdSuffix\s*\+?=""")
        assertEquals("only the debug block sets a suffix", 1, setsSuffix.findAll(build).count())
        assertFalse("the release build must keep ee.nano, no suffix", release.contains(setsSuffix))
        assertEquals("the release block sets its signing once", 1, Regex("""\bsigningConfig\s*=""").findAll(release).count())
        assertTrue(
            "the release build is signed with the debug key when release.debug.key=true",
            release.contains(Regex("""if\s*\(\s*releaseWithDebugKey\s*\)\s*\{?\s*signingConfig\s*=\s*signingConfigs\.getByName\(\s*"debug"\s*\)"""))
        )
    }

    @Test
    fun `the manifest and the classes keep pollen's component names, which pollen's alarms, boot receiver and work rows name`() {
        val document = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
            .parse(repoFile("androidApp/src/main/AndroidManifest.xml"))
        val declared = listOf("application", "activity", "receiver").flatMap { tag ->
            val nodes = document.getElementsByTagName(tag)
            (0 until nodes.length).map { (nodes.item(it) as Element).getAttributeNS(ANDROID_NS, "name") }
        }
        POLLEN_COMPONENTS.forEach { name ->
            assertTrue("$name is not declared in the manifest", name in declared)
            assertEquals("$name must keep its class name", name, Class.forName(name).name)
        }
        assertEquals(POLLEN_SYNC_WORKER, Class.forName(POLLEN_SYNC_WORKER).name)
    }

    private fun block(name: String): String {
        val open = Regex("""(?m)^\s*${Regex.escape(name)}\s*\{""").find(build)
        checkNotNull(open) { "no `$name {` block in androidApp/build.gradle.kts" }
        var depth = 1
        var i = open.range.last + 1
        while (i < build.length && depth > 0) {
            when (build[i]) {
                '{' -> depth++
                '}' -> depth--
            }
            i++
        }
        check(depth == 0) { "the `$name {` block does not close" }
        return build.substring(open.range.last + 1, i - 1)
    }

    private companion object {
        const val POLLEN_VERSION_CODE = 1

        const val POLLEN_VERSION_NAME = "1.0"

        const val POLLEN_APPLICATION_ID = "ee.nano"

        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

        val POLLEN_COMPONENTS = listOf(
            "ee.nano.app.PollenApp",
            "ee.nano.app.MainActivity",
            "ee.nano.notification.MedicationReminderReceiver",
            "ee.nano.notification.BootReminderReceiver",
        )

        const val POLLEN_SYNC_WORKER = "ee.nano.sync.SyncWorker"
    }
}
