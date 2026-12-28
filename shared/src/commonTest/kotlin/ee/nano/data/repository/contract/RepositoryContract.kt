package ee.nano.data.repository.contract

import ee.nano.testsupport.PlatformDatabaseTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds

const val CONTRACT_STAMP = 1_234L

abstract class RepositoryContract<R : Any> : PlatformDatabaseTest() {

    protected abstract fun createRepository(): R

    protected val repository: R by lazy { createRepository() }

    protected suspend fun <T> Flow<T>.awaitValue(expected: T) {
        withContext(Dispatchers.Default) { withTimeout(FLOW_TIMEOUT) { first { it == expected } } }
    }

    protected suspend fun <T> Flow<T>.collectLive(checks: suspend LiveCollection<T>.() -> Unit) = withContext(Dispatchers.Default) {
        coroutineScope {
            val emissions = produceIn(this)
            try {
                LiveCollection(emissions).checks()
            } finally {
                emissions.cancel()
            }
        }
    }

    protected class LiveCollection<T>(private val emissions: ReceiveChannel<T>) {
        suspend fun awaitValue(expected: T) {
            withTimeout(FLOW_TIMEOUT) {
                var value = emissions.receive()
                while (value != expected) value = emissions.receive()
            }
        }
    }

    private companion object {
        val FLOW_TIMEOUT = 5.seconds
    }
}
