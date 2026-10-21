package ee.nano.util

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSLocale
import platform.Foundation.NSMakeRange
import platform.Foundation.NSString
import platform.Foundation.compare
import platform.Foundation.create
import platform.Foundation.precomposedStringWithCanonicalMapping

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual fun collatorComparator(languageTag: String): Comparator<String> {
    val locale = NSLocale(localeIdentifier = languageTag)
    return Comparator<String> { a, b ->
        NSString.create(string = a).compare(b, 0u, NSMakeRange(0u, a.length.toULong()), locale).toInt()
    }
}

@OptIn(BetaInteropApi::class)
actual fun normalizeNfc(text: String): String = NSString.create(string = text).precomposedStringWithCanonicalMapping
