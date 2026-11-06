package ee.nano.ui.analysis

import ee.nano.testsupport.repoFile
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordedPatternsBaselineFrozenSourceTest {

    @Test
    fun `the frozen speed-up card is unchanged`() {
        val actual = FROZEN_CODE_SHA256.keys.associateWith { name ->
            sha256(normalized(repoFile("$FROZEN_DIR/$name").readText()))
        }
        assertEquals(FROZEN_CODE_SHA256, actual)
    }

    @Test
    fun `normalizing drops only the package, imports, header and blank lines and restores the qualifier`() {
        val copy = "package a.b\n\n// header\nimport x.Y\n\nfun f() = formatPollenAverage(1f, lang)\n  // kept\n"
        val production = "package c\nimport z.W\nfun f() = ee.nano.ui.analysis.formatPollenAverage(1f, lang)\n  // kept\n"
        assertEquals(normalized(production), normalized(copy))
        assertEquals("fun f() = formatPollenAverage(1f, lang)\n  // kept", normalized(copy))
    }

    private fun normalized(text: String): String = text.lines()
        .filter { it.isNotBlank() && !it.startsWith("package ") && !it.startsWith("import ") && !it.startsWith("// ") }
        .joinToString("\n")
        .replace("ee.nano.ui.analysis.formatPollenAverage(", "formatPollenAverage(")

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val FROZEN_DIR = "androidApp/src/androidTest/kotlin/ee/nano/ui/analysis/speedupbaseline"

        val FROZEN_CODE_SHA256 = mapOf(
            "CorrelationContent.kt" to "ce1714f25c6eec32c9c147454489deb64daa06e0334b65bc0c608343de2afe29",
            "SymptomPollenValues.kt" to "9d4927e64c7e32fd29633146a2d9114afa55d8a1496d07e5dd5f147411b0bc90",
            "MedicationComparisonOverview.kt" to "4e83f2053d392b959f78b17442421527a73291f01214d326d66569f18adb8d3f",
            "EffectivenessTimeline.kt" to "f2f297701e00e8422e7e27487656712ef4a43ea6f8a95c816b121ced5e1f4017",
            "TimelineColumn.kt" to "c0eb4d6a66939fec2549c4e5ab61bd7981d395ac5b6ad5a6ff2ba1365699b0da"
        )
    }
}
