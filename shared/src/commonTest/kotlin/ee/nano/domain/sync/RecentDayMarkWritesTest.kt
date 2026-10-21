package ee.nano.domain.sync

import ee.nano.domain.model.SymptomMark
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RecentDayMarkWritesTest {

    private var now = 1_000L
    private val writes = RecentDayMarkWrites(clock = { now }, ttlMillis = 60_000L, limit = 2)
    private val mark = SymptomMark(id = 7L, date = DAY)

    @Test
    fun `a mark the listener does not show yet counts - for the account that wrote it`() {
        writes.noteWritten("me", "kid", mark)

        assertEquals(7L, writes.unseen("me", "kid", DAY, emptyList()))
        assertNull(writes.unseen("other", "kid", DAY, emptyList()), "another account")
        assertNull(writes.unseen(null, "kid", DAY, emptyList()), "signed out")
    }

    @Test
    fun `an entry goes once the listener shows it - so a later change elsewhere is not blocked`() {
        writes.noteWritten("me", "kid", mark)

        assertNull(writes.unseen("me", "kid", DAY, listOf(mark)))
        assertNull(writes.unseen("me", "kid", DAY, emptyList()))
    }

    @Test
    fun `an entry older than the lag counts for nothing`() {
        writes.noteWritten("me", "kid", mark)
        now += 60_001L

        assertNull(writes.unseen("me", "kid", DAY, emptyList()))
    }

    @Test
    fun `a tap's removal forgets the day and the oldest entries go first`() {
        writes.noteWritten("me", "kid", mark)
        writes.forgetDay("me", "kid", DAY)
        assertNull(writes.unseen("me", "kid", DAY, emptyList()))

        writes.noteWritten("me", "a", mark)
        writes.noteWritten("me", "b", mark)
        writes.noteWritten("me", "c", mark)
        assertNull(writes.unseen("me", "a", DAY, emptyList()), "dropped beyond the limit")
        assertEquals(7L, writes.unseen("me", "c", DAY, emptyList()))
    }

    private companion object {
        const val DAY = "2026-09-20"
    }
}
