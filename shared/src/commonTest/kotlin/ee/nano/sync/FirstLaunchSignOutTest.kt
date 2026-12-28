package ee.nano.sync

import ee.nano.testsupport.recordingAppLog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FirstLaunchSignOutTest {

    private var signedOut = 0

    private fun rule(databaseExisted: Boolean, hasSession: () -> Boolean) =
        FirstLaunchSignOut(databaseExisted = databaseExisted, hasSession = hasSession, signOut = { signedOut++ })

    @Test
    fun `the first launch signs out a session the Keychain kept`() = recordingAppLog { lines ->
        assertTrue(rule(databaseExisted = false) { true }.run())

        assertEquals(1, signedOut)
        assertEquals(1, lines.count { it.tag == "FirstLaunchSignOut" && it.message == "Signed out the Keychain session left by an earlier install" })
    }

    @Test
    fun `a launch with a diary database keeps its session`() {
        var asked = false

        assertFalse(
            rule(databaseExisted = true) {
                asked = true
                true
            }.run()
        )

        assertEquals(0, signedOut)
        assertFalse(asked, "a later launch does not even read the session")
    }

    @Test
    fun `a first launch without a session signs nothing out`() {
        assertFalse(rule(databaseExisted = false) { false }.run())
        assertEquals(0, signedOut)
    }

    @Test
    fun `a Firebase failure is logged and leaves the session`() = recordingAppLog { lines ->
        assertFalse(rule(databaseExisted = false) { error("no default FirebaseApp") }.run())

        assertEquals(0, signedOut)
        assertEquals(1, lines.count { it.tag == "FirstLaunchSignOut" && it.message == "The session of an earlier install was not signed out" })
    }
}
