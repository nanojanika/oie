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
            "CorrelationContent.kt" to "299abfbd1cb1747fd2c6e37023a19e33db1ac456ced1946eec8a5a6226323a4a",
            "SymptomOieValues.kt" to "03dc86d3c4ed9c10cf59808940a96c88ef4e1ab621e886b9a5a14d56b665dbfd",
            "MedicationComparisonOverview.kt" to "876121afe0a011d373af1c7504b65617ad1f37a0e1dedfb01a93df036411ee2f",
            "EffectivenessTimeline.kt" to "38c3c4e34646cc71c0a8d41898c1267130e5ecde23f9ff3463f693b560eda80d",
            "TimelineColumn.kt" to "d52b131be1e109a593c8395d8d5b820a0de058adc139dd2d3bd81ed6e7dacc35"
        )
    }
}
