package ee.nano.app

import ee.nano.testsupport.repoFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ConnectedTestSetupSourceTest {

    @Test
    fun `firebase json serves the emulators on the app's ports and accepts the app's project id`() {
        val emulators = Json.parseToJsonElement(repoFile("firebase.json").readText()).jsonObject.getValue("emulators").jsonObject
        assertEquals(FirebaseTarget.AUTH_EMULATOR_PORT, emulators.getValue("auth").jsonObject.getValue("port").jsonPrimitive.int)
        assertEquals(FirebaseTarget.FIRESTORE_EMULATOR_PORT, emulators.getValue("firestore").jsonObject.getValue("port").jsonPrimitive.int)
        assertFalse("singleProjectMode must stay false", emulators.getValue("singleProjectMode").jsonPrimitive.boolean)
    }

    @Test
    fun `the app runs in one process, the one the runner configures`() {
        listOf("androidApp/src/main/AndroidManifest.xml", "shared/src/androidMain/AndroidManifest.xml").forEach { path ->
            val manifest = repoFile(path).readText()
            assertFalse("$path: a component in another process would start PollenApp without the runner", manifest.contains("android:process"))
        }
    }
}
