package ee.nano.domain.repository

interface ISyncProfileStore : IUserProfileRepository, IPersonCacheRepository {
    fun setPairingCode(code: String?)

    fun clearPerson(uid: String)

    fun clearProfile()

    fun getShownMessageIds(uid: String): Set<String>
    fun setShownMessageIds(uid: String, ids: Set<String>)

    fun getKnownDependentIds(parentUid: String): Set<String>
    fun setKnownDependentIds(parentUid: String, ids: Set<String>)

    fun restoreLegacyGuestBackup()

    fun neutralizeLegacyGuestSession(): Boolean
}
