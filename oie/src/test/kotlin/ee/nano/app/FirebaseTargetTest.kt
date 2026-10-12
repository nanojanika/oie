package ee.nano.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FirebaseTargetTest {

    private fun resolve(host: String?, marker: Boolean = false, flag: Boolean = false, debugHost: String = "10.0.2.2") =
        FirebaseTarget.resolve(host, connectedRunMarker = marker, debugFirestoreEmulator = flag, debugFirestoreHost = debugHost)

    @Test
    fun `an instrumented run puts Firestore and Auth on the emulators, whatever the flag or marker says`() {
        val expected = FirebaseTarget.Emulators("10.0.2.2", authOnEmulator = true)
        assertEquals(expected, resolve("10.0.2.2", debugHost = "192.168.1.5"))
        assertEquals(expected, resolve("10.0.2.2", flag = true, debugHost = "192.168.1.5"))
        assertEquals(expected, resolve("10.0.2.2", marker = true))
    }

    @Test
    fun `the instrumented run's host wins over the debug host`() {
        assertEquals(FirebaseTarget.Emulators("127.0.0.1", authOnEmulator = true), resolve("127.0.0.1", flag = true))
    }

    @Test
    fun `a blank instrumented host fails instead of falling back to production`() {
        assertThrows(IllegalArgumentException::class.java) { resolve(" ") }
    }

    @Test
    fun `an install that ran connected tests keeps Firebase off outside a run, with or without the flag`() {
        assertEquals(FirebaseTarget.Off, resolve(null, marker = true))
        assertEquals(FirebaseTarget.Off, resolve(null, marker = true, flag = true))
    }

    @Test
    fun `the debug flag alone keeps sign-in on the project`() {
        assertEquals(FirebaseTarget.Emulators("10.0.2.2", authOnEmulator = false), resolve(null, flag = true))
    }

    @Test
    fun `without a run, a marker or the flag the app uses the project`() {
        assertEquals(FirebaseTarget.Production, resolve(null))
    }

    @Test
    fun `only a loopback emulator host escapes android 17's local network block`() {
        listOf("localhost", " LOCALHOST ", "127.0.0.1", "127.0.0.2", "::1", "[::1]").forEach {
            assertEquals(it, true, OieApp.isLoopback(it))
        }
        listOf("10.0.2.2", "192.168.1.5", "host.example", "1270.0.0.1x").forEach {
            assertEquals(it, false, OieApp.isLoopback(it))
        }
    }
}
