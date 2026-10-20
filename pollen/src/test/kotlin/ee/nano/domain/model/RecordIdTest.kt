package ee.nano.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordIdTest {

    @Test
    fun `minted ids are positive and never zero`() {
        repeat(10_000) {
            val id = newRecordId()
            assertTrue("id must be positive but was $id", id > 0L)
        }
    }

    @Test
    fun `minted ids do not collide`() {
        val ids = List(50_000) { newRecordId() }

        assertEquals(ids.size, ids.toSet().size)
    }
}
