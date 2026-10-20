package ee.nano.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NicknameTest {

    @Test
    fun `typing is cut at the limit and a save keeps a trimmed non-blank name only`() {
        val long = "a".repeat(Nickname.MAX_LENGTH + 5)
        assertEquals(Nickname.MAX_LENGTH, Nickname.limit(long).length)
        assertEquals(" Mari ", Nickname.limit(" Mari "))

        assertEquals("Mari", Nickname.normalize("  Mari  "))
        assertEquals(Nickname.MAX_LENGTH, Nickname.normalize(" $long")?.length)
        assertEquals("a".repeat(Nickname.MAX_LENGTH - 1), Nickname.normalize("a".repeat(Nickname.MAX_LENGTH - 1) + " b"))
        assertNull(Nickname.normalize(""))
        assertNull(Nickname.normalize(" \t\n"))
    }
}
