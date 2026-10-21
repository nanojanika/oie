package ee.nano.util

expect fun collatorComparator(languageTag: String): Comparator<String>

expect fun normalizeNfc(text: String): String
