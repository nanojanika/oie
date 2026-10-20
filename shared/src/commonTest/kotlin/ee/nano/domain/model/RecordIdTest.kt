package ee.nano.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecordIdTest {

    @Test
    fun `minted ids are positive and never zero`() {
        repeat(10_000) {
            val id = newRecordId()
            assertTrue(id > 0L, "id must be positive but was $id")
        }
    }

    @Test
    fun `minted ids do not collide`() {
        val ids = List(50_000) { newRecordId() }

        assertEquals(ids.size, ids.toSet().size)
    }
}
