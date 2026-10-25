package ee.nano.app

import ee.nano.testsupport.kotlinWithoutComments
import ee.nano.testsupport.repoFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectedTestSetupSourceTest {

    @Test
    fun `the module runs its connected tests with the emulator runner and fails a run where no test ran`() {
        val build = repoFile("androidApp/build.gradle.kts").readText()
        assertTrue("PollenTestRunner is not the instrumentation runner", build.contains("testInstrumentationRunner = \"ee.nano.PollenTestRunner\""))
        assertTrue("the runner's source is missing", repoFile("androidApp/src/androidTest/kotlin/ee/nano/PollenTestRunner.kt").isFile)
        assertTrue("the zero-test check is gone", build.contains("No test ran on at least one device"))
    }

    @Test
    fun `firebase json serves the emulators on the app's ports and accepts the app's project id`() {
        val emulators = Json.parseToJsonElement(repoFile("firebase.json").readText()).jsonObject.getValue("emulators").jsonObject
        assertEquals(FirebaseTarget.AUTH_EMULATOR_PORT, emulators.getValue("auth").jsonObject.getValue("port").jsonPrimitive.int)
        assertEquals(FirebaseTarget.FIRESTORE_EMULATOR_PORT, emulators.getValue("firestore").jsonObject.getValue("port").jsonPrimitive.int)
        assertFalse("singleProjectMode must stay false", emulators.getValue("singleProjectMode").jsonPrimitive.boolean)
    }

    @Test
    fun `only the debug app may reach the local network, and the runner grants it`() {
        val permission = "android.permission.ACCESS_LOCAL_NETWORK"
        val manifests = listOf("androidApp/src", "shared/src").flatMap { root ->
            repoFile(root).walkTopDown().filter { it.name == "AndroidManifest.xml" }.toList()
        }
        assertEquals(
            "only the debug manifest declares $permission",
            listOf("debug"),
            manifests.filter { it.readText().contains(permission) }.map { it.parentFile?.name }
        )
        val runner = kotlinWithoutComments(repoFile("androidApp/src/androidTest/kotlin/ee/nano/PollenTestRunner.kt").readText())
        assertTrue(
            "the runner no longer grants $permission",
            Regex("""grantRuntimePermission\(\s*targetContext\.packageName,\s*Manifest\.permission\.ACCESS_LOCAL_NETWORK\s*\)""").containsMatchIn(runner)
        )
    }

    @Test
    fun `the app runs in one process, the one the runner configures`() {
        listOf("androidApp/src/main/AndroidManifest.xml", "shared/src/androidMain/AndroidManifest.xml").forEach { path ->
            val manifest = repoFile(path).readText()
            assertFalse("$path: a component in another process would start PollenApp without the runner", manifest.contains("android:process"))
        }
    }
}
