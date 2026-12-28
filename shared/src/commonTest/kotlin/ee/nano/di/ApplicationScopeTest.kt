package ee.nano.di

import ee.nano.di.metro.CoroutineBindings
import ee.nano.testsupport.AppLogRecorder
import ee.nano.util.AppLog
import kotlinx.coroutines.CoroutineExceptionHandler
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
import ee.nano.di.metro.replaceAppGraphForTests
import kotlin.coroutines.ContinuationInterceptor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ApplicationScopeTest {

    private val appLog = AppLogRecorder()

    private val scheduler = TestCoroutineScheduler()
    private val scope = applicationScope(StandardTestDispatcher(scheduler))

    @BeforeTest
    fun setUp() = appLog.start()

    @AfterTest
    fun tearDown() {
        scope.cancel()
        appLog.stop()
    }

    @Test
    fun `an uncaught failure is logged and the other children keep running`() {
        var siblingTicks = 0
        val sibling = scope.launch {
            repeat(3) {
                delay(1.seconds)
                siblingTicks++
            }
        }
        val failing = scope.launch {
            delay(500.milliseconds)
            error("boom")
        }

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
    fun `the bindings give the io and default dispatchers - the analysis runner on the default one and a scope on the io one`() = runTest {
        val io = CoroutineBindings.provideIoDispatcher()
        val appScope = CoroutineBindings.provideApplicationScope(io)
        try {
            assertSame(Dispatchers.IO, io)
            assertSame(Dispatchers.Default, CoroutineBindings.provideDefaultDispatcher())
            assertSame(io, appScope.coroutineContext[ContinuationInterceptor])
            val runner = CoroutineBindings.provideAnalysisRunner(CoroutineBindings.provideDefaultDispatcher())
            val ranOn = runner.compute { currentCoroutineContext()[ContinuationInterceptor] }
            assertSame(Dispatchers.Default, ranOn)
        } finally {
            appScope.cancel()
        }
    }

    @Test
    fun `without the app graph the receivers get one stand-in scope that keeps running`() {
        replaceAppGraphForTests(null)

        val standIn = runningApplicationScope()

        assertSame(standIn, runningApplicationScope())
        assertTrue(standIn.coroutineContext[Job]!!.isActive)
    }

    private class FatalError(message: String) : Error(message)
}
