package ee.nano.di

import ee.nano.data.repository.MedicationRepositoryImpl
import ee.nano.domain.repository.IMedicationCatalog
import ee.nano.domain.repository.IMedicationCourses
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IMedicationTakenLogs
import ee.nano.domain.repository.MedicationChangeSignal
import org.koin.dsl.binds
import org.koin.dsl.module

val medicationModule = module {
    single<IMedicationRepository> { MedicationRepositoryImpl(dao = get()) } binds arrayOf(
        IMedicationCatalog::class, IMedicationCourses::class, IMedicationTakenLogs::class,
    )
    single { MedicationChangeSignal() }
}
