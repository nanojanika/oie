package ee.nano.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingCodeTest {

    @Test
    fun `a code is eight characters from the unambiguous alphabet`() {
        repeat(200) {
            val code = securePairingCode()
            assertEquals(PAIRING_CODE_LENGTH, code.length)
            assertTrue(code, code.all { it in PAIRING_CODE_ALPHABET })
        }
    }

    @Test
    fun `codes vary and use the whole alphabet`() {
        val codes = List(500) { securePairingCode() }
        assertTrue("500 codes should not repeat", codes.toSet().size == codes.size)
        assertEquals(PAIRING_CODE_ALPHABET.toSet(), codes.joinToString("").toSet())
    }

    @Test
    fun `the alphabet leaves out look-alike characters`() {
        assertTrue(PAIRING_CODE_ALPHABET.none { it in "IO01" })
        assertEquals(32, PAIRING_CODE_ALPHABET.length)
    }
}
