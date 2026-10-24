package ee.nano.ui.analysis

import ee.nano.testsupport.repoFile
import ee.nano.testsupport.repoPath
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
        val FROZEN_DIR = listOf(
            "shared/src/androidDeviceTest/kotlin/ee/nano/ui/analysis/speedupbaseline",
            "androidApp/src/androidTest/kotlin/ee/nano/ui/analysis/speedupbaseline",
            "pollen/src/androidTest/kotlin/ee/nano/ui/analysis/speedupbaseline",
        ).firstOrNull { repoPath(it).isDirectory } ?: "shared/src/androidDeviceTest/kotlin/ee/nano/ui/analysis/speedupbaseline"

        val FROZEN_CODE_SHA256 = mapOf(
            "CorrelationContent.kt" to "28fb243c931e2dcd5a0293ff788851fddb045d187ca69230c6b912cae4c2d386",
            "SymptomPollenValues.kt" to "7762edf7e121ccdb58fc759031cadf37d7e4ed25f05e0929a7b09206001442bb",
            "MedicationComparisonOverview.kt" to "f8b571cb128fb5c41073be01bd0d1803ea77ff9c76aa081770f5be8383c3d2dd",
            "EffectivenessTimeline.kt" to "714c368c265711574415c2ac95fbc76033abde63ca41aed813f0029e4731d5a0",
            "TimelineColumn.kt" to "403d64f0d3dc0cbf8b683484dcc417064dfcb7191591ecb1dafe25185d38f3f1"
        )
    }
}
