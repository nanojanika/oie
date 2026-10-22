package ee.nano.testsupport

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

internal fun contrastRatio(a: Color, b: Color): Float {
    require(a.alpha == 1f && b.alpha == 1f) { "contrastRatio needs opaque colours: $a, $b" }
    val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (hi + 0.05f) / (lo + 0.05f)
}
