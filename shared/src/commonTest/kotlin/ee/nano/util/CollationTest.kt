package ee.nano.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CollationTest {

    private val estonian = collatorComparator("et")
    private val english = collatorComparator("en")

    private val words = listOf(
        "üks", "zoo", "täht", "Mõmmi", "šokolaad", "aed", "õun", "sulg", "vesi", "ärka", "Ülo", "mari",
        "žanr", "tähe", "oda", "öö", "sõber", "saba", "Õie", "mommi", "ole", "suur", "tuba", "Mari"
    )

    @Test
    fun `the five stations sort in Estonian and English alike`() {
        val stations = listOf("Tallinn", "Tartu", "Pärnu", "Jõhvi", "Kuressaare")
        assertEquals(listOf("Jõhvi", "Kuressaare", "Pärnu", "Tallinn", "Tartu"), stations.sortedWith(estonian))
        assertEquals(listOf("Jõhvi", "Kuressaare", "Pärnu", "Tallinn", "Tartu"), stations.sortedWith(english))
    }

    @Test
    fun `Estonian puts s-caron after s and z-caron after z before t and the vowels with marks after v`() {
        assertEquals(
            listOf(
                "aed", "mari", "Mari", "mommi", "Mõmmi", "oda", "ole", "saba", "sulg", "suur", "sõber", "šokolaad",
                "zoo", "žanr", "tuba", "tähe", "täht", "vesi", "Õie", "õun", "ärka", "öö", "üks", "Ülo"
            ),
            words.sortedWith(estonian)
        )
    }

    @Test
    fun `English sorts the Estonian letters as variants of their base letters`() {
        assertEquals(
            listOf(
                "aed", "ärka", "mari", "Mari", "mommi", "Mõmmi", "oda", "Õie", "ole", "öö", "õun", "saba", "sõber",
                "šokolaad", "sulg", "suur", "tähe", "täht", "tuba", "üks", "Ülo", "vesi", "žanr", "zoo"
            ),
            words.sortedWith(english)
        )
    }

    @Test
    fun `a lowercase letter sorts before its capital and a composed letter equals its decomposed form`() {
        assertTrue(estonian.compare("mari", "Mari") < 0)
        assertTrue(english.compare("mari", "Mari") < 0)
        assertEquals(0, estonian.compare("õ", "õ"))
        assertTrue(estonian.compare("mommi", "Mõmmi") < 0, "o before õ, whatever the case")
    }

    @Test
    fun `NFC composes an o and a combining tilde into o-tilde and leaves composed text as it is`() {
        assertEquals("õ", normalizeNfc("õ"))
        assertEquals("Mõmmi", normalizeNfc("Mõmmi"))
        assertEquals("Mõmmi", normalizeNfc("Mõmmi"))
        assertEquals("İlse", normalizeNfc("İlse"), "I with a combining dot above is the capital dotted I")
        assertEquals("Å", normalizeNfc("Å"), "the Angstrom sign composes to A with a ring")
        assertEquals("", normalizeNfc(""))
    }
}
