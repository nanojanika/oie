package ee.nano.di

import ee.nano.app.BuildFlags
import ee.nano.data.local.DatabaseBuilderFactory
import ee.nano.data.local.IosDatabaseBuilderFactory
import ee.nano.data.local.KeyValueStore
import ee.nano.data.local.UserDefaultsStore
import ee.nano.data.local.UserProfileStore
import ee.nano.data.repository.CacheFileSystem
import ee.nano.data.repository.CsvFilePlatform
import ee.nano.data.repository.IosCacheFileSystem
import ee.nano.data.repository.IosCsvFilePlatform
import ee.nano.notification.InstallReplanMarker
import ee.nano.notification.IosInstallReplanMarker
import ee.nano.notification.REMINDER_FIRE_LOG_PREFS
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin
import org.koin.core.KoinApplication
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

fun iosPlatformModule(flags: BuildFlags = BuildFlags.PRODUCTION): Module = module {
    single { flags }
    single<DatabaseBuilderFactory> { IosDatabaseBuilderFactory() }
    single<KeyValueStore>(named(UserProfileStore.PREFS_NAME)) { UserDefaultsStore(UserProfileStore.PREFS_NAME) }
    single<KeyValueStore>(named(REMINDER_FIRE_LOG_PREFS)) { UserDefaultsStore(REMINDER_FIRE_LOG_PREFS) }
    single<CacheFileSystem> { IosCacheFileSystem(cachesDirectory()) }
    single<CsvFilePlatform> { IosCsvFilePlatform() }
    single<InstallReplanMarker> { IosInstallReplanMarker() }
    single<HttpClientEngine> { Darwin.create() }
}

fun initKoinIos(debug: Boolean): KoinApplication =
    initKoin(iosPlatformModule(if (debug) BuildFlags.PRODUCTION.copy(debug = true) else BuildFlags.PRODUCTION))

private fun cachesDirectory(): String =
    NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).first() as String
