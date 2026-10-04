package ee.nano.testsupport

import android.app.Application
import ee.nano.di.databaseModule
import ee.nano.di.medicationModule
import ee.nano.di.profileModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin

internal fun startReceiverKoin(app: Application) {
    stopKoin()
    startKoin {
        androidContext(app)
        modules(databaseModule, profileModule, medicationModule)
    }
}

internal fun stopReceiverKoin() = stopKoin()
