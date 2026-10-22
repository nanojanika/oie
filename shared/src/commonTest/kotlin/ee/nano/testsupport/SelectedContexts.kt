package ee.nano.testsupport

import ee.nano.data.repository.SelectedContextRepositoryImpl
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.util.IClock
import kotlin.time.Clock

internal fun selectedContextRepository(
    profiles: IUserProfileRepository = FakeUserProfileRepository(),
    clock: IClock = TestClock(Clock.System.now())
): SelectedContextRepositoryImpl = SelectedContextRepositoryImpl(profiles, clock)
