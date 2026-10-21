package ee.nano.di

import ee.nano.data.remote.PollenRepository
import ee.nano.data.repository.CsvFileWriterImpl
import ee.nano.data.repository.DayMarkRepositoryImpl
import ee.nano.data.repository.DiaryEntryRepositoryImpl
import ee.nano.data.repository.LocalDataWipeImpl
import ee.nano.data.repository.OutboxRepositoryImpl
import ee.nano.data.repository.PendingCleanupRepositoryImpl
import ee.nano.data.repository.PendingExportFileStoreImpl
import ee.nano.data.repository.PollenForecastRepository
import ee.nano.data.repository.SelectedContextRepositoryImpl
import ee.nano.data.repository.SymptomCatalogRepositoryImpl
import ee.nano.domain.repository.*
import ee.nano.domain.usecase.DayWriteLocks
import org.koin.dsl.bind
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val repositoryModule = module {

    single<IPollenRepository> { PollenRepository(api = get(), clock = get(), scope = get(), ioDispatcher = get(IO_DISPATCHER)) }

    single { PollenForecastRepository(dataSource = get(), clock = get(), scope = get()) } bind IPollenForecastRepository::class

    single<IDiaryEntryRepository> { DiaryEntryRepositoryImpl(dao = get()) }

    singleOf(::SymptomCatalogRepositoryImpl) { bind<ISymptomCatalogRepository>() }

    single<IDayMarkRepository> { DayMarkRepositoryImpl(dao = get()) }

    singleOf(::PendingCleanupRepositoryImpl) { bind<IPendingCleanupRepository>() }

    singleOf(::OutboxRepositoryImpl) { bind<IOutboxRepository>() }

    singleOf(::LocalDataWipeImpl) { bind<ILocalDataWipe>() }

    singleOf(::SelectedContextRepositoryImpl) { bind<ISelectedContextRepository>() }

    single<IPendingExportFileStore> { PendingExportFileStoreImpl(files = get(), io = get(IO_DISPATCHER)) }

    single<ICsvFileWriter> {
        CsvFileWriterImpl(files = get(), platform = get(), io = get(IO_DISPATCHER))
    }

    singleOf(::DayWriteLocks)
}
