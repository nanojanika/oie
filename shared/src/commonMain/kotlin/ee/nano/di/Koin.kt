package ee.nano.di

import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.KoinAppDeclaration
import org.koin.mp.KoinPlatformTools
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

@OptIn(ExperimentalAtomicApi::class)
fun initKoin(vararg platformModules: Module, appDeclaration: KoinAppDeclaration = {}): KoinApplication {
    val running = KoinPlatformTools.defaultContext().getOrNull()
    if (running != null) startedKoinApplication.load()?.takeIf { it.koin === running }?.let { return it }
    return startKoin {
        appDeclaration()
        modules(commonModules + platformModules)
    }.also { startedKoinApplication.store(it) }
}

@OptIn(ExperimentalAtomicApi::class)
private val startedKoinApplication = AtomicReference<KoinApplication?>(null)
