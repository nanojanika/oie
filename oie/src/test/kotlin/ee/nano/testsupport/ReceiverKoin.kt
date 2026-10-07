package ee.nano.testsupport

import android.app.Application
import ee.nano.di.coroutineModule
import ee.nano.di.databaseModule
import ee.nano.di.medicationModule
import ee.nano.di.profileModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin

internal fun startReceiverKoin(app: Application) {
    stopKoin()
    startKoin {
        androidContext(app)
        modules(coroutineModule, databaseModule, profileModule, medicationModule)
    }
}

internal fun stopReceiverKoin() {
    GlobalContext.getOrNull()?.getOrNull<CoroutineScope>()?.let { scope ->
        runBlocking { withTimeout(10_000) { scope.coroutineContext[Job]?.cancelAndJoin() } }
    }
    stopKoin()
}
