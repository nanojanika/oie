package ee.nano.testsupport

import ee.nano.util.IClock
import kotlin.time.Instant

internal class TestClock(var now: Instant) : IClock {
    constructor(iso: String) : this(Instant.parse(iso))

    override fun nowInstant(): Instant = now
}
