package ee.nano.testsupport

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher

@OptIn(ExperimentalCoroutinesApi::class)
internal fun virtualTimeAppScope(scheduler: TestCoroutineScheduler = TestCoroutineScheduler()): CoroutineScope =
    CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(scheduler))
