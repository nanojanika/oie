package ee.nano.util

import java.text.Collator
import java.text.Normalizer
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

class CollationJvmTest {

    private val words = listOf(
        "üks", "zoo", "täht", "Mõmmi", "šokolaad", "aed", "õun", "sulg", "vesi", "ärka", "Ülo", "mari", "žanr", "tähe", "oda",
        "öö", "sõber", "saba", "Õie", "mommi", "ole", "suur", "tuba", "Mari", "a b", "ab", "a-b", "wiki", "a", "A", "b", "B", "š", "s",
        "ž", "z", "õ", "ä", "ö", "ü", "u", "o", "Zoo", "Žanr", "Šokolaad", "Saba", "Tallinn", "Tartu", "Pärnu", "Jõhvi", "Kuressaare",
        "é", "e", "õ", "õ", "Mari Liis", "Mari-Liis", "Mariliis", ""
    )

    @Test
    fun `the comparator orders as java-text-Collator for the Estonian and English tags`() {
        listOf("et", "et-EE", "en").forEach { tag ->
            val collator = Collator.getInstance(Locale.forLanguageTag(tag))
            assertEquals(words.sortedWith(collator), words.sortedWith(collatorComparator(tag)), tag)
            words.forEach { a ->
                words.forEach { b -> assertEquals(collator.compare(a, b), collatorComparator(tag).compare(a, b), "$tag: [$a] vs [$b]") }
            }
        }
    }

    @Test
    fun `normalizeNfc is java-text-Normalizer in Form NFC`() {
        (words + listOf("õ", "Mõmmi", "İlse", "Å", "åb", "ẛ̣", "ﬁ", "Å", "Ω")).forEach { text ->
            assertEquals(Normalizer.normalize(text, Normalizer.Form.NFC), normalizeNfc(text), text)
        }
    }
}
