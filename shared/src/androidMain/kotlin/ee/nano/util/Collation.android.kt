package ee.nano.util

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

actual fun collatorComparator(languageTag: String): Comparator<String> {
    val collator = Collator.getInstance(Locale.forLanguageTag(languageTag))
    return Comparator<String> { a, b -> collator.compare(a, b) }
}

actual fun normalizeNfc(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)
