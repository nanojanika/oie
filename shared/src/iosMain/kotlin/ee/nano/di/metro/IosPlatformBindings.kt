package ee.nano.di.metro

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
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
import ee.nano.util.temporaryDirectoryPath
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin

@BindingContainer
@ContributesTo(AppScope::class)
object IosPlatformBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun provideDatabaseBuilderFactory(): DatabaseBuilderFactory = IosDatabaseBuilderFactory()

    @Provides
    @SingleIn(AppScope::class)
    @Named(UserProfileStore.PREFS_NAME)
    fun provideProfilePrefs(): KeyValueStore = UserDefaultsStore(UserProfileStore.PREFS_NAME)

    @Provides
    @SingleIn(AppScope::class)
    @Named(REMINDER_FIRE_LOG_PREFS)
    fun provideReminderFireLogPrefs(): KeyValueStore = UserDefaultsStore(REMINDER_FIRE_LOG_PREFS)

    @Provides
    @SingleIn(AppScope::class)
    fun provideCacheFileSystem(): CacheFileSystem = IosCacheFileSystem(temporaryDirectoryPath())

    @Provides
    @SingleIn(AppScope::class)
    fun provideCsvFilePlatform(): CsvFilePlatform = IosCsvFilePlatform()

    @Provides
    @SingleIn(AppScope::class)
    fun provideInstallReplanMarker(): InstallReplanMarker = IosInstallReplanMarker()

    @Provides
    @SingleIn(AppScope::class)
    fun provideHttpClientEngine(): HttpClientEngine = Darwin.create()
}
