package ee.nano.di

import ee.nano.domain.repository.IAnalysisRunner
import ee.nano.util.AppLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import ee.nano.di.metro.appGraphOrNull

internal fun applicationScope(dispatcher: CoroutineDispatcher): CoroutineScope =
    CoroutineScope(
        SupervisorJob() + dispatcher + CoroutineExceptionHandler { _, error ->
            AppLog.e(APP_SCOPE_TAG, "Uncaught exception in the application scope", error)
            if (error is Error) throw error
        }
    )

internal fun runningApplicationScope(): CoroutineScope =
    appGraphOrNull?.applicationScope ?: standaloneApplicationScope

private val standaloneApplicationScope: CoroutineScope by lazy { applicationScope(Dispatchers.IO) }

internal const val APP_SCOPE_TAG = "AppScope"

internal class DispatcherAnalysisRunner(private val dispatcher: CoroutineDispatcher) : IAnalysisRunner {
    override suspend fun <T> compute(block: suspend () -> T): T = withContext(dispatcher) { block() }
}
