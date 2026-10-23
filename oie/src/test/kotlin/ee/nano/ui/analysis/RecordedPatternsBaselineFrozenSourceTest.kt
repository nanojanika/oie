package ee.nano.ui.analysis

import ee.nano.testsupport.repoFile
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordedPatternsBaselineFrozenSourceTest {

    @Test
    fun `the frozen baseline card is unchanged`() {
        val actual = FROZEN_CODE_SHA256.keys.associateWith { name ->
            sha256(normalized(repoFile("$FROZEN_DIR/$name").readText()))
        }
        assertEquals(FROZEN_CODE_SHA256, actual)
    }

    @Test
    fun `normalizing drops only the package, imports, header and blank lines and restores the qualifier`() {
        val copy = "package a.b\n\n// header\nimport x.Y\n\nfun f() = formatOieAverage(1f, lang)\n  // kept\n"
        val production = "package c\nimport z.W\nfun f() = ee.nano.ui.analysis.formatOieAverage(1f, lang)\n  // kept\n"
        assertEquals(normalized(production), normalized(copy))
        assertEquals("fun f() = formatOieAverage(1f, lang)\n  // kept", normalized(copy))
    }

    private fun normalized(text: String): String = text.lines()
        .filter { it.isNotBlank() && !it.startsWith("package ") && !it.startsWith("import ") && !it.startsWith("// ") }
        .joinToString("\n")
        .replace("ee.nano.ui.analysis.formatOieAverage(", "formatOieAverage(")

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val FROZEN_DIR = "oie/src/androidTest/kotlin/ee/nano/ui/analysis/baseline"

        val FROZEN_CODE_SHA256 = mapOf(
            "CorrelationContent.kt" to "57aec7992e29c71baec7cb6a3eb02ae79081c42c5d2c00b3f2bab01a0ccb67dd",
            "SymptomOieValues.kt" to "c954fdb2a78dc1f99a3e0594aac103eca147bcb13aedcc68a3e93d8605f1d81e",
            "MedicationComparisonOverview.kt" to "283c8409e8d346b0b0685f226b712671c072b0917726d56cb8f94df44eeb48ec",
            "EffectivenessTimeline.kt" to "e4dccb82d8925d2b73746e0fd6aa4ba33d8ab7446a8224b266d2b65e2d63ed92",
            "TimelineColumn.kt" to "baa4d0219d89efdc24c9b3a10a6105c3a6a56d2f15159da9dc621568f0d5126c"
        )
    }
}
