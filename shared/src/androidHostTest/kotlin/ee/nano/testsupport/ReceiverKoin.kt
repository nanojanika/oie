package ee.nano.testsupport

import android.app.Application
import ee.nano.app.BuildFlags
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.UserProfileStore
import ee.nano.di.androidPlatformModule
import ee.nano.di.coroutineModule
import ee.nano.di.databaseModule
import ee.nano.di.medicationModule
import ee.nano.di.profileModule
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.notification.MedicationReminderScheduler
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

private val RECEIVER_TEST_FLAGS = BuildFlags(debug = true, useFirebaseEmulators = false, firebaseEmulatorHost = "", firebaseDebugProduction = false)

private val receiverReminderModule = module {
    singleOf(::MedicationReminderScheduler) { bind<IMedicationReminderScheduler>() }
}

internal fun startReceiverKoin(app: Application, clock: IClock = DefaultClock()) {
    stopKoin()
    startKoin {
        androidContext(app)
        modules(
            coroutineModule, databaseModule, profileModule, medicationModule, receiverReminderModule,
            androidPlatformModule(app, RECEIVER_TEST_FLAGS), module { single { clock } },
        )
    }
}

internal fun receiverScheduler(): MedicationReminderScheduler = GlobalContext.get().get()

internal fun receiverDatabase(): DiaryDatabase = GlobalContext.get().get()

internal fun receiverProfileStore(): UserProfileStore = GlobalContext.get().get()

internal fun closeReceiverDatabase() {
    GlobalContext.getOrNull()?.let { koin -> runCatching { koin.getOrNull<DiaryDatabase>()?.close() } }
}

internal fun stopReceiverKoin() {
    GlobalContext.getOrNull()?.getOrNull<CoroutineScope>()?.let { scope ->
        runBlocking { withTimeout(10_000) { scope.coroutineContext[Job]?.cancelAndJoin() } }
    }
    closeReceiverDatabase()
    stopKoin()
}
