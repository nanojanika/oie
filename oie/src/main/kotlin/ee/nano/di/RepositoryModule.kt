package ee.nano.di

import ee.nano.data.local.UserProfileStore
import ee.nano.data.remote.OieRepository
import ee.nano.data.repository.OieForecastRepository
import ee.nano.data.repository.DiaryRepositoryImpl
import ee.nano.data.repository.MedicationRepositoryImpl
import ee.nano.domain.repository.IDiaryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.repository.IUserProfileRepository
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.bind
import org.koin.dsl.module

val repositoryModule = module {

    single { OieRepository(get()) } bind IOieRepository::class

    single { OieForecastRepository(get()) } bind IOieForecastRepository::class

    single<IDiaryRepository> { DiaryRepositoryImpl(get()) }

    single<IMedicationRepository> { MedicationRepositoryImpl(get()) }

    single { UserProfileStore(androidContext()) } bind IUserProfileRepository::class
}
