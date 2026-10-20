package ee.nano.domain.model

import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals

class MedicationTakenLogHashJvmTest {

    private fun pollenFactId(canonicalEntryId: Long, date: String): Long {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("medication-taken|$canonicalEntryId|$date".toByteArray(Charsets.UTF_8))
        val positive = ByteBuffer.wrap(digest, 0, Long.SIZE_BYTES).long and Long.MAX_VALUE
        return positive.takeIf { it != 0L } ?: 1L
    }

    @Test
    fun `the common fact id is pollen's JVM fact id for every input the golden test checks`() {
        val inputs = listOf(
            900L to "2026-05-04", 42L to "2026-08-14", 51L to "2026-05-04", 77L to "2026-06-03", 9L to "2026-06-02",
            3L to "2026-05-01", 7L to "2026-05-01",
            Long.MAX_VALUE to "2026-12-31", -1L to "2026-05-04",
            9L to "2026-06-03", 90L to "2026-06-02",
        )
        inputs.forEach { (id, date) ->
            assertEquals(pollenFactId(id, date), medicationTakenFactId(id, date), "medication-taken|$id|$date")
        }
    }
}
