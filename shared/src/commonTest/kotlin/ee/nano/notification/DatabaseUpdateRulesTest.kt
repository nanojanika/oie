package ee.nano.notification

import ee.nano.domain.enum.DatabaseOpenFailure
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals

class DatabaseUpdateRulesTest {

    @Test
    fun `failureOf tells a schema failure from every other open failure`() {
        assertEquals(DatabaseOpenFailure.NEEDS_UPDATE, failureOf(IllegalStateException("A migration from 1 to 2")))
        assertEquals(
            DatabaseOpenFailure.CANNOT_OPEN,
            failureOf(IllegalStateException("${DatabaseUpdateRules.ROOM_LOCK_FAILURE} at /data/pollen_diary.db"))
        )
        assertEquals(DatabaseOpenFailure.CANNOT_OPEN, failureOf(IOException("read-only file system")))
    }
}
