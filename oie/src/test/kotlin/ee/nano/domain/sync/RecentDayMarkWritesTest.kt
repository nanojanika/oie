package ee.nano.domain.sync

import ee.nano.domain.model.SymptomMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecentDayMarkWritesTest {

    private var now = 1_000L
    private val writes = RecentDayMarkWrites(clock = { now }, ttlMillis = 60_000L, limit = 2)
    private val mark = SymptomMark(id = 7L, date = DAY)

    @Test
    fun `a mark the listener does not show yet counts, for the account that wrote it`() {
        writes.noteWritten("me", "kid", mark)

        assertEquals(7L, writes.unseen("me", "kid", DAY, emptyList()))
        assertNull("another account", writes.unseen("other", "kid", DAY, emptyList()))
        assertNull("signed out", writes.unseen(null, "kid", DAY, emptyList()))
    }

    @Test
    fun `an entry goes once the listener shows it, so a later change elsewhere is not blocked`() {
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
        assertNull("dropped beyond the limit", writes.unseen("me", "a", DAY, emptyList()))
        assertEquals(7L, writes.unseen("me", "c", DAY, emptyList()))
    }

    private companion object {
        const val DAY = "2026-09-20"
    }
}
