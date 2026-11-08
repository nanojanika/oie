package ee.nano.sync

import kotlin.test.Test
import kotlin.test.assertEquals

class IosRawDocumentDataTest {

    @Test
    fun `every kept value goes to the SDK's own object and comes back the same`() {
        val kept = mapOf<String, Any?>(
            "text" to "Pea valutab",
            "flag" to true,
            "off" to false,
            "count" to 7L,
            "dose" to 0.1,
            "updatedAt" to KeptTimestamp(1_761_000_000L, 123_456_789),
            "none" to null,
            "symptoms" to listOf(1L, "x", null, mapOf("id" to 2L)),
            "place" to KeptGeoPoint(59.43, 24.75),
            "bytes" to KeptBlob(byteArrayOf(1, -2, 127)),
            "empty" to KeptBlob(byteArrayOf()),
        )

        assertEquals(kept, rawDocumentDataOf(kept).kept())
    }
}
