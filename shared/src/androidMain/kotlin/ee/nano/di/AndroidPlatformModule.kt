package ee.nano.di

import android.content.Context
import ee.nano.app.BuildFlags
import ee.nano.data.local.AndroidDatabaseBuilderFactory
import ee.nano.data.local.DatabaseBuilderFactory
import ee.nano.data.local.KeyValueStore
import ee.nano.data.local.UserProfileStore
import ee.nano.data.local.keyValueStore
import ee.nano.data.repository.AndroidCsvFilePlatform
import ee.nano.data.repository.CacheFileSystem
import ee.nano.data.repository.CsvFilePlatform
import ee.nano.data.repository.JvmCacheFileSystem
import ee.nano.notification.AndroidInstallReplanMarker
import ee.nano.notification.InstallReplanMarker
import ee.nano.data.remote.okHttpUserAgentInterceptor
import ee.nano.notification.REMINDER_FIRE_LOG_PREFS
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module

fun androidPlatformModule(context: Context, flags: BuildFlags): Module {
    val appContext = context.applicationContext
    return module {
        single { flags }
        single<DatabaseBuilderFactory> { AndroidDatabaseBuilderFactory(appContext) }
        single<KeyValueStore>(named(UserProfileStore.PREFS_NAME)) { appContext.keyValueStore(UserProfileStore.PREFS_NAME) }
        single<KeyValueStore>(named(REMINDER_FIRE_LOG_PREFS)) { appContext.keyValueStore(REMINDER_FIRE_LOG_PREFS) }
        single<CacheFileSystem> { JvmCacheFileSystem(appContext.cacheDir) }
        single<CsvFilePlatform> { AndroidCsvFilePlatform(appContext) }
        single<InstallReplanMarker> { AndroidInstallReplanMarker(appContext) }
        single<HttpClientEngine> { OkHttp.create { addInterceptor(okHttpUserAgentInterceptor) } }
    }
}
