package ee.nano.util

import kotlin.time.Clock
import kotlin.time.Instant

interface IClock {
    fun nowInstant(): Instant
    fun nowIso(): String = nowInstant().toString()

    fun nowMillis(): Long = nowInstant().toEpochMilliseconds()
}

class DefaultClock : IClock {
    override fun nowInstant(): Instant = Clock.System.now()
}
