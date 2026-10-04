package ee.nano.notification

import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IUserProfileRepository
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

internal object ReminderProfiles : KoinComponent {
    val profile: IUserProfileRepository get() = get()
    val personCache: IPersonCacheRepository get() = get()
}
