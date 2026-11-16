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

    @Test
    fun `typed code input is uppercased and keeps only code characters`() {
        assertEquals("ABCDEFGH", normalizePairingCodeInput("abcd efgh"))
        assertEquals("ABCDEFGH", normalizePairingCodeInput("ABCD-EFGH"))
        assertEquals("ABCDEFGH", normalizePairingCodeInput(" ab\tcd\nef–gh. "))
        assertEquals("", normalizePairingCodeInput("O0I1"))
        assertEquals("", normalizePairingCodeInput("oi"))
        assertEquals("ABCD", normalizePairingCodeInput("AOB0C1DI"))
        assertEquals("", normalizePairingCodeInput("ÄÖÜÕ"))
    }

    @Test
    fun `typed code input is cut to the code length after the other characters are dropped`() {
        assertEquals("ABCDEFGH", normalizePairingCodeInput("ABCDEFGHJ"))
        assertEquals("ABCDEFGH", normalizePairingCodeInput("A B C D E F G H J K"))
        assertEquals("ABCDEFGH", normalizePairingCodeInput("ABCD EFGH"))
        assertEquals(PAIRING_CODE_LENGTH, normalizePairingCodeInput(PAIRING_CODE_ALPHABET).length)
    }

    @Test
    fun `every generated code passes through the input unchanged`() {
        repeat(200) {
            val code = securePairingCode()
            assertEquals(code, normalizePairingCodeInput(code))
            assertEquals(code, normalizePairingCodeInput(code.lowercase()))
        }
    }
}
