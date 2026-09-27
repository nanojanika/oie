package ee.nano.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OiePaletteTest {

    private val baseline = lightColorScheme()

    private val completedRoles: Map<String, (ColorScheme) -> Color> = mapOf(
        "tertiary" to { it.tertiary },
        "tertiaryContainer" to { it.tertiaryContainer },
        "onTertiaryContainer" to { it.onTertiaryContainer },
        "errorContainer" to { it.errorContainer },
        "onErrorContainer" to { it.onErrorContainer },
        "surfaceTint" to { it.surfaceTint },
        "inverseSurface" to { it.inverseSurface },
        "inverseOnSurface" to { it.inverseOnSurface },
        "inversePrimary" to { it.inversePrimary },
        "outlineVariant" to { it.outlineVariant },
        "surfaceDim" to { it.surfaceDim },
        "surfaceContainerLow" to { it.surfaceContainerLow },
        "surfaceContainer" to { it.surfaceContainer },
        "surfaceContainerHigh" to { it.surfaceContainerHigh },
        "surfaceContainerHighest" to { it.surfaceContainerHighest },
    )

    @Test
    fun `every completed role differs from the Material 3 baseline`() {
        val stillBaseline = completedRoles.filter { (_, role) -> role(LightColors) == role(baseline) }.keys
        assertTrue("Roles still on the Material 3 baseline: $stillBaseline", stillBaseline.isEmpty())
    }

    @Test
    fun `roles that are white on purpose stay white`() {
        assertEquals(Color.White, LightColors.onTertiary)
        assertEquals(Color.White, LightColors.surfaceBright)
        assertEquals(Color.White, LightColors.surfaceContainerLowest)
    }

    @Test
    fun `text roles on the new containers meet WCAG AA contrast`() {
        val pairs = mapOf(
            "onTertiary on tertiary" to (LightColors.onTertiary to LightColors.tertiary),
            "onTertiaryContainer on tertiaryContainer" to (LightColors.onTertiaryContainer to LightColors.tertiaryContainer),
            "onErrorContainer on errorContainer" to (LightColors.onErrorContainer to LightColors.errorContainer),
            "inverseOnSurface on inverseSurface" to (LightColors.inverseOnSurface to LightColors.inverseSurface),
            "inversePrimary (snackbar action) on inverseSurface" to (LightColors.inversePrimary to LightColors.inverseSurface),
            "onSurface on surfaceContainerHighest" to (LightColors.onSurface to LightColors.surfaceContainerHighest),
        )
        val failing = pairs.filterValues { (fg, bg) -> contrast(fg, bg) < 4.5f }
            .map { (name, c) -> "$name: ${"%.2f".format(contrast(c.first, c.second))}:1" }
        assertTrue("Below 4.5:1: $failing", failing.isEmpty())
    }

    @Test
    fun `tertiary is the symptom-feeling magenta, apart from every medication colour`() {
        assertEquals(symptomFeelingColor(1), LightColors.tertiaryContainer)
        assertEquals(symptomFeelingColor(4), LightColors.tertiary)
        assertEquals(symptomFeelingTextColor(1), LightColors.onTertiaryContainer)
        val medication = MedicationDistinctColors + listOf(MedicationBlue, MedicationTeal, MedicationPurple, MedicationAmber, MedicationGrey)
        val clashes = listOf(LightColors.tertiary, LightColors.tertiaryContainer).filter { it in medication }
        assertTrue("Tertiary roles reuse a medication colour: $clashes", clashes.isEmpty())
    }

    @Test
    fun `surface containers step down from white to the darkest neutral`() {
        val steps = listOf(
            LightColors.surfaceContainerLowest,
            LightColors.surfaceContainerLow,
            LightColors.surfaceContainer,
            LightColors.surfaceContainerHigh,
            LightColors.surfaceContainerHighest,
        ).map { it.luminance() }
        assertEquals(Color.White, LightColors.surfaceContainerLowest)
        assertTrue("Container luminance must strictly decrease: $steps", steps.zipWithNext().all { (a, b) -> a > b })
        assertTrue("surfaceDim must be darker than every container", LightColors.surfaceDim.luminance() < steps.last())
    }

    @Test
    fun `the soft divider is outlineVariant at one fixed alpha`() {
        assertEquals(LightColors.outlineVariant.copy(alpha = SubtleDividerAlpha), LightColors.subtleDivider)
    }

    @Test
    fun `no main source outside the theme writes the marked-day red or an ad-hoc divider alpha`() {
        val sourceRoot = projectFile("oie/src/main/kotlin")
        val sources = sourceRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("No Kotlin sources found under $sourceRoot", sources.isNotEmpty())
        val home = "ee/nano/ui/theme/OieTheme.kt"
        val forbidden = Regex("""(?i)0x(ff)?e53935|outlineVariant\s*\.\s*copy\s*\(""")
        val comments = Regex("""/\*[\s\S]*?\*/|//[^\n]*""")

        val offenders = sources
            .map { it.relativeTo(sourceRoot).invariantSeparatorsPath to comments.replace(it.readText(), "") }
            .filter { (path, code) -> path != home && forbidden.containsMatchIn(code) }
            .map { it.first }

        assertTrue(
            "Use SymptomMarkColor / colorScheme.subtleDivider instead, in:\n" + offenders.joinToString("\n"),
            offenders.isEmpty()
        )
    }

    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private fun projectFile(relativePath: String): File {
        var dir = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("Could not locate the project root from ${File("").absolutePath}")
        }
        return File(dir, relativePath)
    }
}
