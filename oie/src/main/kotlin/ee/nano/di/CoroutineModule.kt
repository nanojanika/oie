package ee.nano.di

import ee.nano.util.AppLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.context.GlobalContext
import org.koin.core.qualifier.named
import org.koin.dsl.module

val IO_DISPATCHER = named("io")

val coroutineModule = module {
    single<CoroutineDispatcher>(IO_DISPATCHER) { Dispatchers.IO }
    single { applicationScope(get(IO_DISPATCHER)) }
}

internal fun applicationScope(dispatcher: CoroutineDispatcher): CoroutineScope =
    CoroutineScope(
        SupervisorJob() + dispatcher + CoroutineExceptionHandler { _, error ->
            AppLog.e(APP_SCOPE_TAG, "Uncaught exception in the application scope", error)
            if (error is Error) throw error
        }
    )

internal fun runningApplicationScope(): CoroutineScope =
    GlobalContext.getOrNull()?.getOrNull<CoroutineScope>() ?: standaloneApplicationScope

private val standaloneApplicationScope: CoroutineScope by lazy { applicationScope(Dispatchers.IO) }

internal const val APP_SCOPE_TAG = "AppScope"
