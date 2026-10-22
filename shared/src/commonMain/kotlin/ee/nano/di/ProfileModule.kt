package ee.nano.di

import ee.nano.data.local.UserProfileStore
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.domain.repository.IUserProfileRepository
import org.koin.core.qualifier.named
import org.koin.dsl.binds
import org.koin.dsl.module

val profileModule = module {
    single { UserProfileStore(get(named(UserProfileStore.PREFS_NAME))) } binds arrayOf(
        IUserProfileRepository::class, IPersonCacheRepository::class, ISyncProfileStore::class,
    )
}
