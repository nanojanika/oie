package ee.nano.data.repository.contract

import android.app.Application
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
abstract class RepositoryContract<R : Any> {

    protected abstract fun createRepository(): R

    protected val repository: R by lazy { createRepository() }

    protected suspend fun <T> Flow<T>.awaitValue(expected: T) {
        withTimeout(FLOW_TIMEOUT_MILLIS) { first { it == expected } }
    }

    private companion object {
        const val FLOW_TIMEOUT_MILLIS = 5_000L
    }
}
