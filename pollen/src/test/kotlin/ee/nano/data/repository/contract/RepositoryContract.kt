package ee.nano.data.repository.contract

import android.app.Application
import ee.nano.testsupport.RobolectricSdk
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.withTimeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

const val CONTRACT_STAMP = 1_234L

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
abstract class RepositoryContract<R : Any> {

    protected abstract fun createRepository(): R

    protected val repository: R by lazy { createRepository() }

    protected suspend fun <T> Flow<T>.awaitValue(expected: T) {
        withTimeout(FLOW_TIMEOUT_MILLIS) { first { it == expected } }
    }

    protected suspend fun <T> Flow<T>.collectLive(checks: suspend LiveCollection<T>.() -> Unit) = coroutineScope {
        val emissions = produceIn(this)
        try {
            LiveCollection(emissions).checks()
        } finally {
            emissions.cancel()
        }
    }

    protected class LiveCollection<T>(private val emissions: ReceiveChannel<T>) {
        suspend fun awaitValue(expected: T) {
            withTimeout(FLOW_TIMEOUT_MILLIS) {
                var value = emissions.receive()
                while (value != expected) value = emissions.receive()
            }
        }
    }

    private companion object {
        const val FLOW_TIMEOUT_MILLIS = 5_000L
    }
}
