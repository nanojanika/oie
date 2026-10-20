package ee.nano.util

import java.time.Instant

interface IClock {
    fun nowInstant(): Instant
    fun nowIso(): String = nowInstant().toString()

    fun nowMillis(): Long = nowInstant().toEpochMilli()
}

class DefaultClock : IClock {
    override fun nowInstant(): Instant = Instant.now()
}
