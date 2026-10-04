package ee.nano.testsupport

import android.app.Application
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.UserProfileStore
import ee.nano.data.repository.MedicationRepositoryImpl
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IUserProfileRepository
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.binds
import org.koin.dsl.module

internal fun startReceiverKoin(app: Application) {
    stopKoin()
    startKoin {
        androidContext(app)
        modules(module {
            single { UserProfileStore(androidContext()) } binds arrayOf(IUserProfileRepository::class, IPersonCacheRepository::class)
            single<IMedicationRepository> { MedicationRepositoryImpl(DiaryDatabase.getInstance(androidContext()).medicationDao()) }
        })
    }
}

internal fun stopReceiverKoin() = stopKoin()
