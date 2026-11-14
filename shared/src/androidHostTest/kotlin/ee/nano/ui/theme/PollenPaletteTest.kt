package ee.nano.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import ee.nano.testsupport.contrastRatio
import ee.nano.testsupport.repoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PollenPaletteTest {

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
        val failing = pairs.filterValues { (fg, bg) -> contrastRatio(fg, bg) < 4.5f }
            .map { (name, c) -> "$name: ${"%.2f".format(contrastRatio(c.first, c.second))}:1" }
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
        val sourceRoots = PALETTE_SOURCE_ROOTS.map(::repoFile)
        val sources = sourceRoots.flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { root to it }.toList() }
        assertTrue("No Kotlin sources found under $sourceRoots", sources.isNotEmpty())
        val home = "ee/nano/ui/theme/PollenTheme.kt"
        val forbidden = Regex("""(?i)0x(ff)?e53935|outlineVariant\s*\.\s*copy\s*\(""")
        val comments = Regex("""/\*[\s\S]*?\*/|//[^\n]*""")

        val offenders = sources
            .map { (root, file) -> file.relativeTo(root).invariantSeparatorsPath to comments.replace(file.readText(), "") }
            .filter { (path, code) -> path != home && forbidden.containsMatchIn(code) }
            .map { it.first }

        assertTrue(
            "Use colorScheme.symptomMark / colorScheme.subtleDivider instead, in:\n" + offenders.joinToString("\n"),
            offenders.isEmpty()
        )
    }
}

private val PALETTE_SOURCE_ROOTS = listOf(
    "shared/src/commonMain/kotlin",
    "shared/src/androidMain/kotlin",
    "shared/src/iosMain/kotlin",
    "androidApp/src/main/kotlin",
)
