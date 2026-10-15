package ee.nano.testsupport

import ee.nano.data.repository.SelectedContextRepositoryImpl
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.util.IClock
import java.time.Instant

internal fun selectedContextRepository(
    profiles: IUserProfileRepository = FakeUserProfileRepository(),
    clock: IClock = TestClock(Instant.now())
): SelectedContextRepositoryImpl = SelectedContextRepositoryImpl(profiles, clock)
