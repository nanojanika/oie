package ee.nano.sync

import ee.nano.domain.model.PendingRemoteCleanup
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_QUICK_MARK
import ee.nano.domain.model.PendingRemoteCleanup.Companion.KIND_DELETE_SYMPTOM_MARK
import ee.nano.domain.model.QuickMark
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TombstoneFilterTest {

    private val day = "2026-05-04"
    private val a = QuickMark(id = 1L, date = day, icon = "🌧", updatedAt = 40L)
    private val b = QuickMark(id = 2L, date = day, icon = "🌞")
    private val stamp: (QuickMark) -> Pair<Long, Long> = { it.id to it.updatedAt }

    @Test
    fun `only the delete kinds become tombstones, each with its delete time`() {
        val cleanups = listOf(
            PendingRemoteCleanup(id = 1, kind = PendingRemoteCleanup.KIND_DIARY_ENTRY, loserId = 5L, survivorId = 6L),
            PendingRemoteCleanup.tombstone(KIND_DELETE_QUICK_MARK, 2L, "dep", deletedAt = 50L).copy(id = 2)
        )

        assertEquals(mapOf(Tombstone(KIND_DELETE_QUICK_MARK, "dep", 2L) to 50L), tombstonesOf(cleanups))
    }

    @Test
    fun `the owner's mirror hides a tombstoned id of its kind only, and reads live`() {
        val mirror = MutableStateFlow(listOf(a, b))
        val stones = MutableStateFlow(emptyMap<Tombstone, Long>())
        val shown = mirror.hidingTombstoned(stones, KIND_DELETE_QUICK_MARK, stamp)

        assertEquals(listOf(a, b), shown.value)

        stones.value = mapOf(
            Tombstone(KIND_DELETE_QUICK_MARK, null, 2L) to 50L,
            Tombstone(KIND_DELETE_SYMPTOM_MARK, null, 1L) to 50L,
            Tombstone(KIND_DELETE_QUICK_MARK, "dep", 1L) to 50L
        )
        assertEquals(listOf(a), shown.value)
        assertSame("an unchanged read is not recomputed", shown.value, shown.value)

        stones.value = emptyMap()
        assertEquals("the delete returned: a copy still delivered shows again", listOf(a, b), shown.value)
    }

    @Test
    fun `a copy written after the delete stays visible`() {
        val mirror = MutableStateFlow(listOf(a, b))
        val stones = MutableStateFlow(mapOf(Tombstone(KIND_DELETE_QUICK_MARK, null, 1L) to 39L))

        assertEquals(listOf(a, b), mirror.hidingTombstoned(stones, KIND_DELETE_QUICK_MARK, stamp).value)

        stones.value = mapOf(Tombstone(KIND_DELETE_QUICK_MARK, null, 1L) to 40L)
        assertEquals(listOf(b), mirror.hidingTombstoned(stones, KIND_DELETE_QUICK_MARK, stamp).value)
    }

    @Test
    fun `a per-person mirror hides a tombstone for that person only`() {
        val mirror = MutableStateFlow(mapOf("dep" to listOf(a, b), "child" to listOf(a, b)))
        val stones = MutableStateFlow(mapOf(Tombstone(KIND_DELETE_QUICK_MARK, "dep", 1L) to 50L))

        val shown = mirror.hidingTombstonedByPerson(stones, KIND_DELETE_QUICK_MARK, stamp)

        assertEquals(mapOf("dep" to listOf(b), "child" to listOf(a, b)), shown.value)
    }

    @Test
    fun `collectors see each distinct state`() = runTest(UnconfinedTestDispatcher()) {
        val mirror = MutableStateFlow(listOf(a, b))
        val stones = MutableStateFlow(emptyMap<Tombstone, Long>())
        val shown = mirror.hidingTombstoned(stones, KIND_DELETE_QUICK_MARK, stamp)
        val seen = mutableListOf<List<QuickMark>>()
        val job = launch { shown.toList(seen) }

        stones.value = mapOf(Tombstone(KIND_DELETE_QUICK_MARK, null, 1L) to 50L)
        stones.value = mapOf(Tombstone(KIND_DELETE_QUICK_MARK, null, 1L) to 50L, Tombstone(KIND_DELETE_QUICK_MARK, "dep", 2L) to 50L)
        mirror.value = listOf(a)
        job.cancel()

        assertEquals(listOf(listOf(a, b), listOf(b), emptyList()), seen)
    }
}
