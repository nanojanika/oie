package ee.nano.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import ee.nano.domain.enum.OieSeverity
import ee.nano.ui.analysis.components.TimelineBadgeColors
import ee.nano.ui.analysis.components.timelineBadgeColors
import ee.nano.ui.common.oieLevelLabel
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class OieSeverityStyleTest {

    private class Expected(
        val color: Long,
        val badgeColor: Long,
        val badgeIcon: ImageVector?,
        val timeline: (ColorScheme) -> TimelineBadgeColors,
        val a11yKey: String?
    )

    private val expected = mapOf(
        OieSeverity.NONE to Expected(
            0xFF9E9E9E, 0xFF3AB734, Icons.Filled.ThumbUp,
            { TimelineBadgeColors(it.surfaceContainerLow, it.onSurface, border = null) }, null
        ),
        OieSeverity.LOW to Expected(
            0xFF43A047, 0xFF3AB734, Icons.Filled.ThumbUp,
            { TimelineBadgeColors(it.primaryContainer, it.onPrimaryContainer, border = Color(0xFF43A047)) },
            "calendar.legend.oie_low"
        ),
        OieSeverity.MODERATE to Expected(
            0xFFF9A825, 0xFFEFEF33, null,
            { TimelineBadgeColors(it.secondaryContainer, it.onSecondaryContainer, border = null) },
            "calendar.legend.oie_mod"
        ),
        OieSeverity.HIGH to Expected(
            0xFFE65100, 0xFFF13838, Icons.Filled.ThumbDown,
            { TimelineBadgeColors(it.errorContainer, it.onErrorContainer, border = null) },
            "calendar.legend.oie_high"
        )
    )

    private val schemes = listOf(LightColors, darkColorScheme())

    private fun expectedFor(level: OieSeverity): Expected =
        requireNotNull(expected[level]) { "add $level to expected" }

    @Test
    fun `colour and badge colour match the base values`() {
        OieSeverity.entries.forEach { level ->
            val want = expectedFor(level)
            assertEquals("$level color", Color(want.color), level.color)
            assertEquals("$level style color", Color(want.color), level.style.color)
            assertEquals("$level badge", Color(want.badgeColor), level.style.badgeColor)
        }
    }

    @Test
    fun `badge icon matches the base icon`() {
        OieSeverity.entries.forEach { level ->
            assertEquals("$level icon", expectedFor(level).badgeIcon, level.style.badgeIcon)
        }
    }

    @Test
    fun `timeline colours are the base scheme roles in light and dark`() {
        assertNotEquals(LightColors.primaryContainer, darkColorScheme().primaryContainer)
        schemes.forEach { scheme ->
            OieSeverity.entries.forEach { level ->
                assertEquals("$level timeline", expectedFor(level).timeline(scheme), timelineBadgeColors(level, scheme))
            }
        }
    }

    @Test
    fun `a11y label matches the base string in both languages`() {
        AppLanguage.entries.forEach { lang ->
            OieSeverity.entries.forEach { level ->
                val want = expectedFor(level).a11yKey?.let { AppStrings.get(it, lang) }
                assertEquals("$level $lang", want, oieLevelLabel(level, lang))
            }
        }
        assertEquals(null, oieLevelLabel(OieSeverity.NONE, AppLanguage.ET))
    }

    @Test
    fun `constant names and order are unchanged`() {
        assertEquals(listOf("NONE", "LOW", "MODERATE", "HIGH"), OieSeverity.entries.map { it.name })
    }
}
