package ee.nano.domain.repository

interface IPersonCacheRepository {
    fun getPersonName(uid: String?): String?
    fun savePersonName(uid: String, name: String)

    fun getPersonType(uid: String): String?
    fun savePersonType(uid: String, type: String)

    fun getPersonAvatar(uid: String): String?
    fun savePersonAvatar(uid: String, avatar: String)

    fun savePersonInactive(uid: String, inactive: Boolean)
    fun isPersonInactive(uid: String): Boolean

    fun removedDependentHeldSince(uid: String): Long?
    fun holdRemovedDependent(uid: String, sinceMillis: Long)
    fun releaseRemovedDependent(uid: String)

    companion object {
        const val TYPE_CHILD     = "child"
        const val TYPE_DEPENDENT = "dependent"
    }
}
