package ee.nano.di.metro

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import ee.nano.di.DispatcherAnalysisRunner
import ee.nano.di.applicationScope
import ee.nano.domain.repository.IAnalysisRunner
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

@BindingContainer
@ContributesTo(AppScope::class)
object ClockBindings {
    @Provides
    @SingleIn(AppScope::class)
    fun provideClock(): IClock = DefaultClock()
}

@BindingContainer
@ContributesTo(AppScope::class)
object CoroutineBindings {
    @Provides
    @SingleIn(AppScope::class)
    @Named(IO_DISPATCHER)
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @SingleIn(AppScope::class)
    @Named(DEFAULT_DISPATCHER)
    fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Provides
    @SingleIn(AppScope::class)
    fun provideAnalysisRunner(@Named(DEFAULT_DISPATCHER) dispatcher: CoroutineDispatcher): IAnalysisRunner =
        DispatcherAnalysisRunner(dispatcher)

    @Provides
    @SingleIn(AppScope::class)
    fun provideApplicationScope(@Named(IO_DISPATCHER) dispatcher: CoroutineDispatcher): CoroutineScope =
        applicationScope(dispatcher)
}
