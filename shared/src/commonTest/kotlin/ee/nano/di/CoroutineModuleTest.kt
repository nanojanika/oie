package ee.nano.di

import ee.nano.domain.repository.IAnalysisRunner
import ee.nano.testsupport.AppLogRecorder
import ee.nano.util.AppLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.definition.Kind
import kotlin.coroutines.ContinuationInterceptor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CoroutineModuleTest {

    private val appLog = AppLogRecorder()

    private val scheduler = TestCoroutineScheduler()
    private val scope = applicationScope(StandardTestDispatcher(scheduler))

    @BeforeTest
    fun setUp() = appLog.start()

    @AfterTest
    fun tearDown() {
        scope.cancel()
        stopKoin()
        appLog.stop()
    }

    @Test
    fun `an uncaught failure is logged and the other children keep running`() {
        var siblingTicks = 0
        val sibling = scope.launch { repeat(3) { delay(1_000); siblingTicks++ } }
        val failing = scope.launch { delay(500); error("boom") }

        scheduler.advanceUntilIdle()

        assertTrue(failing.isCancelled)
        assertEquals(3, siblingTicks)
        assertTrue(sibling.isCompleted && !sibling.isCancelled)
        assertTrue(scope.coroutineContext[Job]!!.isActive, "the scope itself survives")
        val logged = appLog.lines.single { it.tag == APP_SCOPE_TAG }
        assertEquals(AppLog.PRIORITY_ERROR, logged.priority)
        assertEquals("boom", logged.error?.message)
    }

    @Test
    fun `a cancelled child is not logged`() {
        val child = scope.launch { awaitCancellation() }
        scheduler.runCurrent()

        child.cancel()
        scheduler.advanceUntilIdle()

        assertTrue(child.isCancelled)
        assertFalse(appLog.lines.any { it.tag == APP_SCOPE_TAG })
    }

    @Test
    fun `an uncaught error is logged and rethrown - so it still ends the process`() {
        val handler = scope.coroutineContext[CoroutineExceptionHandler]!!
        val failure = FatalError("full")

        val thrown = assertFailsWith<FatalError> { handler.handleException(scope.coroutineContext, failure) }

        assertSame(failure, thrown)
        assertSame(failure, appLog.lines.single { it.tag == APP_SCOPE_TAG }.error)
    }

    @Test
    fun `the module binds the io and default dispatchers - the analysis runner and one application scope - all singles`() = runTest {
        val koin = startKoin { modules(coroutineModule) }.koin
        val appScope = koin.get<CoroutineScope>()
        try {
            val dispatcher = koin.get<CoroutineDispatcher>(IO_DISPATCHER)

            assertSame(Dispatchers.IO, dispatcher)
            assertSame(Dispatchers.Default, koin.get<CoroutineDispatcher>(DEFAULT_DISPATCHER))
            assertSame(appScope, koin.get<CoroutineScope>())
            assertSame(dispatcher, appScope.coroutineContext[ContinuationInterceptor])
            assertEquals(List(4) { Kind.Singleton }, coroutineDefinitionKinds())
            val ranOn = koin.get<IAnalysisRunner>().compute { currentCoroutineContext()[ContinuationInterceptor] }
            assertSame(Dispatchers.Default, ranOn)
            assertSame(appScope, runningApplicationScope(), "the receivers' accessor finds Koin's scope")
        } finally {
            appScope.cancel()
        }
    }

    @Test
    fun `without koin the receivers get one stand-in scope that keeps running`() {
        stopKoin()

        val standIn = runningApplicationScope()

        assertSame(standIn, runningApplicationScope())
        assertTrue(standIn.coroutineContext[Job]!!.isActive)
    }

    @OptIn(KoinInternalApi::class)
    private fun coroutineDefinitionKinds(): List<Kind> =
        coroutineModule.mappings.values.map { it.beanDefinition }.distinct().map { it.kind }

    private class FatalError(message: String) : Error(message)
}
