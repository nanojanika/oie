package ee.nano.domain.repository

interface ISyncProfileStore : IUserProfileRepository, IPersonCacheRepository {
    fun setPairingCode(code: String?)

    fun clearPerson(uid: String)

    fun clearProfile()

    fun getShownMessageIds(uid: String): Set<String>
    fun setShownMessageIds(uid: String, ids: Set<String>)

    fun getKnownDependentIds(parentUid: String): Set<String>
    fun setKnownDependentIds(parentUid: String, ids: Set<String>)

    fun pendingIdentitySwitches(): Set<String>

    fun finishIdentitySwitch(oldUids: Set<String>)

    fun dependentsToAdopt(): Set<String>
    fun addDependentsToAdopt(ids: Set<String>)
    fun removeDependentToAdopt(id: String)

    fun unlinkedChildIds(): Set<String>
    fun addUnlinkedChildId(uid: String)
    fun removeUnlinkedChildIds(ids: Set<String>)

    fun restoreLegacyGuestBackup()

    fun neutralizeLegacyGuestSession(): Boolean
}
