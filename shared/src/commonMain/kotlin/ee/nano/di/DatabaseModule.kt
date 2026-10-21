package ee.nano.di

import ee.nano.app.BuildFlags
import ee.nano.data.local.DatabaseBuilderFactory
import ee.nano.data.local.DiaryDatabase
import ee.nano.data.local.SqlLoggingDriver
import org.koin.dsl.module

val databaseModule = module {
    single<DiaryDatabase> {
        val factory = get<DatabaseBuilderFactory>()
        val flags = get<BuildFlags>()
        DiaryDatabase.buildDatabase(factory.builder(), if (flags.debug) SqlLoggingDriver(factory.driver()) else factory.driver())
    }
    single { get<DiaryDatabase>().diaryDao() }
    single { get<DiaryDatabase>().symptomDao() }
    single { get<DiaryDatabase>().medicationDao() }
}
