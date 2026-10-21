package ee.nano.data.repository

import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.updateAndFetch
import kotlin.time.Clock

fun interface RowStamp {
    fun next(): Long

    companion object {
        val System: RowStamp = MonotonicRowStamp { Clock.System.now().toEpochMilliseconds() }
    }
}

@OptIn(ExperimentalAtomicApi::class)
class MonotonicRowStamp(private val clock: () -> Long) : RowStamp {
    private val last = AtomicLong(0L)

    override fun next(): Long = last.updateAndFetch { previous -> maxOf(clock(), previous + 1) }
}
