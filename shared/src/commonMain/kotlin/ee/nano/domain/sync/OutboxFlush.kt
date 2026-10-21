package ee.nano.domain.sync

import kotlinx.coroutines.Job

fun interface OutboxFlush {
    fun flushOutbox(): Job
}
