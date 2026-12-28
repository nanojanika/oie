package ee.nano.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import platform.darwin.NSObject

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

    @Test
    fun `a readable copy reads the SDK's own objects and turns an unknown one into null`() {
        val kept = mapOf<String, Any?>(
            "flag" to true,
            "count" to 7L,
            "dose" to 0.5,
            "createdAt" to KeptTimestamp(1_761_000_000L, 123_000_000),
            "none" to null,
            "symptoms" to listOf(mapOf("symptomId" to 11L, "isCustom" to true)),
        )

        @Suppress("UNCHECKED_CAST")
        val native = rawDocumentDataOf(kept).native as Map<Any?, Any?>
        val withUnknown = RawDocumentData(native + ("ref" to NSObject()))

        assertEquals(kept + ("ref" to null), withUnknown.readable())
        assertTrue(runCatching { withUnknown.kept() }.exceptionOrNull() is IllegalArgumentException)
    }
}
