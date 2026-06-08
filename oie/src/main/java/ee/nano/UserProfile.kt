package ee.nano

import android.content.Context
import android.content.SharedPreferences

data class UserProfile(
    val nickname: String = "",
    val avatar: String = "🦊",
    val role: String = ROLE_CHILD,
    val firebaseUid: String? = null,
    val pairingCode: String? = null,
    val defaultTab: String = "",
    val selectedStation: Int = OieStation.DEFAULT.id
) {
    val isParent: Boolean get() = role == ROLE_PARENT
    val isChild:  Boolean get() = role == ROLE_CHILD

    val resolvedDefaultTab: String get() = when {
        defaultTab.isNotBlank() -> defaultTab
        isParent                -> DEFAULT_TAB_OIE
        else                    -> DEFAULT_TAB_SYMPTOM
    }

    companion object {
        const val ROLE_CHILD  = "child"
        const val ROLE_PARENT = "parent"

        const val DEFAULT_TAB_SYMPTOM = "symptom"
        const val DEFAULT_TAB_ALLERGY = "allergy"
        const val DEFAULT_TAB_OIE  = "oie"
    }
}

val AVATAR_OPTIONS = listOf(
    "🦊", "🐱", "🐶", "🦄", "🐸",
    "🦋", "🐞", "🦉", "🐰", "🐻",
    "🐼", "🐨"
)

class UserProfileStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(): UserProfile = UserProfile(
        nickname         = prefs.getString(KEY_NICKNAME, "") ?: "",
        avatar           = prefs.getString(KEY_AVATAR, "🦊") ?: "🦊",
        role             = prefs.getString(KEY_ROLE, UserProfile.ROLE_CHILD) ?: UserProfile.ROLE_CHILD,
        firebaseUid      = prefs.getString(KEY_FIREBASE_UID, null),
        pairingCode      = prefs.getString(KEY_PAIRING_CODE, null),
        defaultTab       = prefs.getString(KEY_DEFAULT_TAB, "") ?: "",
        selectedStation  = prefs.getInt(KEY_SELECTED_STATION, OieStation.DEFAULT.id)
    )

    fun save(profile: UserProfile) {
        val ed = prefs.edit()
        ed.putString(KEY_NICKNAME, profile.nickname)
        ed.putString(KEY_AVATAR, profile.avatar)
        ed.putString(KEY_ROLE, profile.role)
        if (profile.firebaseUid != null) ed.putString(KEY_FIREBASE_UID, profile.firebaseUid)
        else ed.remove(KEY_FIREBASE_UID)
        if (profile.pairingCode != null) ed.putString(KEY_PAIRING_CODE, profile.pairingCode)
        else ed.remove(KEY_PAIRING_CODE)
        ed.putString(KEY_DEFAULT_TAB, profile.defaultTab)
        ed.putInt(KEY_SELECTED_STATION, profile.selectedStation)
        ed.apply()
    }

    fun isSetupComplete(): Boolean =
        prefs.getString(KEY_NICKNAME, null)?.isNotBlank() == true

    fun setFirebaseUid(uid: String) {
        prefs.edit().putString(KEY_FIREBASE_UID, uid).apply()
    }

    fun setPairingCode(code: String?) {
        if (code != null) prefs.edit().putString(KEY_PAIRING_CODE, code).apply()
        else              prefs.edit().remove(KEY_PAIRING_CODE).apply()
    }

    fun setDefaultTab(tab: String) {
        prefs.edit().putString(KEY_DEFAULT_TAB, tab).apply()
    }

    fun setSelectedStation(stationId: Int) {
        prefs.edit().putInt(KEY_SELECTED_STATION, stationId).apply()
    }

    fun getSelectedStation(): OieStation =
        OieStation.fromIdOrDefault(prefs.getInt(KEY_SELECTED_STATION, OieStation.DEFAULT.id))

    fun saveLinkedChildUids(uids: List<String>) {
        prefs.edit()
            .putStringSet(KEY_LINKED_CHILDREN, uids.toSet())
            .apply()
    }

    fun getLinkedChildUids(): Set<String> =
        prefs.getStringSet(KEY_LINKED_CHILDREN, emptySet()) ?: emptySet()

    private companion object {
        const val PREFS_NAME             = "user_profile"
        const val KEY_NICKNAME           = "nickname"
        const val KEY_AVATAR             = "avatar"
        const val KEY_ROLE               = "role"
        const val KEY_FIREBASE_UID       = "firebase_uid"
        const val KEY_PAIRING_CODE       = "pairing_code"
        const val KEY_LINKED_CHILDREN    = "linked_children"
        const val KEY_DEFAULT_TAB        = "default_tab"
        const val KEY_SELECTED_STATION   = "selected_station"
    }
}
