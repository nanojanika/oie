package ee.nano.data.repository

import java.util.concurrent.atomic.AtomicLong

fun interface RowStamp {
    fun next(): Long

    companion object {
        val System: RowStamp = MonotonicRowStamp(java.lang.System::currentTimeMillis)
    }
}

class MonotonicRowStamp(private val clock: () -> Long) : RowStamp {
    private val last = AtomicLong(0L)

    override fun next(): Long = last.updateAndGet { previous -> maxOf(clock(), previous + 1) }
}
