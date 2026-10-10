package ee.nano.di

import android.util.Log
import ee.nano.domain.repository.IAnalysisRunner
import ee.nano.testsupport.AppLogRule
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.definition.Kind
import kotlin.coroutines.ContinuationInterceptor

@OptIn(ExperimentalCoroutinesApi::class)
class CoroutineModuleTest {

    @get:Rule
    val appLog = AppLogRule()

    private val scheduler = TestCoroutineScheduler()
    private val scope = applicationScope(StandardTestDispatcher(scheduler))

    @After
    fun tearDown() {
        scope.cancel()
        stopKoin()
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
        assertTrue("the scope itself survives", scope.coroutineContext[Job]!!.isActive)
        val logged = appLog.lines.single { it.tag == APP_SCOPE_TAG }
        assertEquals(Log.ERROR, logged.priority)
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
    fun `an uncaught error is logged and rethrown, so it still ends the process`() {
        val handler = scope.coroutineContext[CoroutineExceptionHandler]!!
        val failure = OutOfMemoryError("full")

        val thrown = assertThrows(OutOfMemoryError::class.java) { handler.handleException(scope.coroutineContext, failure) }

        assertSame(failure, thrown)
        assertSame(failure, appLog.lines.single { it.tag == APP_SCOPE_TAG }.error)
    }

    @Test
    fun `the module binds the io and default dispatchers, the analysis runner and one application scope, all singles`() {
        val koin = startKoin { modules(coroutineModule) }.koin
        val appScope = koin.get<CoroutineScope>()
        try {
            val dispatcher = koin.get<CoroutineDispatcher>(IO_DISPATCHER)

            assertSame(Dispatchers.IO, dispatcher)
            assertSame(Dispatchers.Default, koin.get<CoroutineDispatcher>(DEFAULT_DISPATCHER))
            assertSame(appScope, koin.get<CoroutineScope>())
            assertSame(dispatcher, appScope.coroutineContext[ContinuationInterceptor])
            assertEquals(List(4) { Kind.Singleton }, coroutineDefinitionKinds())
            val ranOn = runBlocking { koin.get<IAnalysisRunner>().compute { currentCoroutineContext()[ContinuationInterceptor] } }
            assertSame(Dispatchers.Default, ranOn)
            assertSame("the receivers' accessor finds Koin's scope", appScope, runningApplicationScope())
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
}
