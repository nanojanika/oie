package ee.nano.di

import org.koin.core.module.Module

val commonModules: List<Module> = listOf(
    coroutineModule, databaseModule, dataModule, repositoryModule, profileModule, medicationModule,
)
