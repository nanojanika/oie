package ee.nano.di.metro

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import ee.nano.data.local.AndroidDatabaseBuilderFactory
import ee.nano.data.local.DatabaseBuilderFactory
import ee.nano.data.local.KeyValueStore
import ee.nano.data.local.UserProfileStore
import ee.nano.data.local.keyValueStore
import ee.nano.data.remote.okHttpUserAgentInterceptor
import ee.nano.data.repository.AndroidCsvFilePlatform
import ee.nano.data.repository.CacheFileSystem
import ee.nano.data.repository.CsvFilePlatform
import ee.nano.data.repository.JvmCacheFileSystem
import ee.nano.notification.AndroidInstallReplanMarker
import ee.nano.notification.InstallReplanMarker
import ee.nano.notification.REMINDER_FIRE_LOG_PREFS
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp

@BindingContainer
@ContributesTo(AppScope::class)
object AndroidPlatformBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun provideDatabaseBuilderFactory(context: Context): DatabaseBuilderFactory =
        AndroidDatabaseBuilderFactory(context.applicationContext)

    @Provides
    @SingleIn(AppScope::class)
    @Named(UserProfileStore.PREFS_NAME)
    fun provideProfilePrefs(context: Context): KeyValueStore =
        context.applicationContext.keyValueStore(UserProfileStore.PREFS_NAME)

    @Provides
    @SingleIn(AppScope::class)
    @Named(REMINDER_FIRE_LOG_PREFS)
    fun provideReminderFireLogPrefs(context: Context): KeyValueStore =
        context.applicationContext.keyValueStore(REMINDER_FIRE_LOG_PREFS)

    @Provides
    @SingleIn(AppScope::class)
    fun provideCacheFileSystem(context: Context): CacheFileSystem = JvmCacheFileSystem(context.applicationContext.cacheDir)

    @Provides
    @SingleIn(AppScope::class)
    fun provideCsvFilePlatform(context: Context): CsvFilePlatform = AndroidCsvFilePlatform(context.applicationContext)

    @Provides
    @SingleIn(AppScope::class)
    fun provideInstallReplanMarker(context: Context): InstallReplanMarker =
        AndroidInstallReplanMarker(context.applicationContext)

    @Provides
    @SingleIn(AppScope::class)
    fun provideHttpClientEngine(): HttpClientEngine = OkHttp.create { addInterceptor(okHttpUserAgentInterceptor) }
}
