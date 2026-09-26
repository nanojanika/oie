package ee.nano.data.local

import android.content.Context
import android.content.SharedPreferences
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.util.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class UserProfileStore(context: Context) : IUserProfileRepository {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _showSymptomsFlow = MutableStateFlow(getShowSymptoms())
    override val showSymptomsFlow: StateFlow<Boolean> = _showSymptomsFlow.asStateFlow()

    private val _profileFlow = MutableStateFlow(get())
    val profileFlow: StateFlow<UserProfile> = _profileFlow.asStateFlow()

    override fun get(): UserProfile = UserProfile(
        nickname         = prefs.getString(KEY_NICKNAME, "") ?: "",
        avatar           = prefs.getString(KEY_AVATAR, "🦊") ?: "🦊",
        role             = prefs.getString(KEY_ROLE, UserProfile.ROLE_CHILD) ?: UserProfile.ROLE_CHILD,
        firebaseUid      = prefs.getString(KEY_FIREBASE_UID, null),
        pairingCode      = prefs.getString(KEY_PAIRING_CODE, null),
        defaultTab       = prefs.getString(KEY_DEFAULT_TAB, "") ?: "",
        selectedStation  = prefs.getInt(KEY_SELECTED_STATION, OieStation.DEFAULT.id),
        showSymptoms     = prefs.getBoolean(KEY_SHOW_SYMPTOMS, true),
        isInactive       = prefs.getBoolean(KEY_IS_INACTIVE, false),
        pendingDeletion  = prefs.getBoolean(KEY_PENDING_DELETION, false)
    )

    private fun publishProfile() {
        _profileFlow.value = get()
    }

    override fun getLanguage(): AppLanguage =
        if (prefs.getString(KEY_LANGUAGE, "et") == "en") AppLanguage.EN else AppLanguage.ET

    override fun setLanguage(lang: AppLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, if (lang == AppLanguage.EN) "en" else "et").apply()
    }

    override fun save(profile: UserProfile) {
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
        ed.putBoolean(KEY_SHOW_SYMPTOMS, profile.showSymptoms)
        ed.putBoolean(KEY_IS_INACTIVE, profile.isInactive)
        ed.putBoolean(KEY_PENDING_DELETION, profile.pendingDeletion)
        ed.apply()
        _showSymptomsFlow.value = profile.showSymptoms
        publishProfile()
    }

    override fun isSetupComplete(): Boolean =
        prefs.getString(KEY_NICKNAME, null)?.isNotBlank() == true

    override fun setFirebaseUid(uid: String) {
        prefs.edit().putString(KEY_FIREBASE_UID, uid).apply()
        publishProfile()
    }

    fun setPairingCode(code: String?) {
        if (code != null) prefs.edit().putString(KEY_PAIRING_CODE, code).apply()
        else              prefs.edit().remove(KEY_PAIRING_CODE).apply()
        publishProfile()
    }

    fun setDefaultTab(tab: String) {
        prefs.edit().putString(KEY_DEFAULT_TAB, tab).apply()
        publishProfile()
    }

    fun savePersonName(uid: String, name: String) {
        prefs.edit().putString("person_name_$uid", name).apply()
    }

    fun getPersonName(uid: String?): String? {
        if (uid == null) return get().nickname
        return prefs.getString("person_name_$uid", null)
    }

    override fun savePersonType(uid: String, type: String) {
        prefs.edit().putString("person_type_$uid", type).apply()
    }

    override fun getPersonType(uid: String): String? {
        return prefs.getString("person_type_$uid", null)
    }

    override fun setSelectedStation(stationId: Int) {
        prefs.edit().putInt(KEY_SELECTED_STATION, stationId).apply()
        publishProfile()
    }

    override fun getSelectedStation(): OieStation =
        OieStation.fromIdOrDefault(prefs.getInt(KEY_SELECTED_STATION, OieStation.DEFAULT.id))

    override fun getShowSymptoms(): Boolean = prefs.getBoolean(KEY_SHOW_SYMPTOMS, true)

    override fun setShowSymptoms(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_SYMPTOMS, show).apply()
        _showSymptomsFlow.value = show
        publishProfile()
    }

    fun clearProfile() {
        val lang = prefs.getString(KEY_LANGUAGE, "et") ?: "et"
        prefs.edit().clear().putString(KEY_LANGUAGE, lang).apply()
        _showSymptomsFlow.value = true
        publishProfile()
    }

    fun getMonitoredSymptomIds(): Set<Long> {
        val s = prefs.getString(KEY_MONITORED_SYMPTOM_IDS, null) ?: return emptySet()
        return s.split(",").mapNotNull { it.toLongOrNull() }.toSet()
    }

    fun setMonitoredSymptomIds(ids: Set<Long>) {
        if (ids.isEmpty()) {
            prefs.edit().remove(KEY_MONITORED_SYMPTOM_IDS).apply()
        } else {
            prefs.edit().putString(KEY_MONITORED_SYMPTOM_IDS, ids.joinToString(",")).apply()
        }
    }

    fun saveLinkedChildUids(uids: List<String>) {
        prefs.edit()
            .putStringSet(KEY_LINKED_CHILDREN, uids.toSet())
            .apply()
    }

    fun getLinkedChildUids(): Set<String> =
        prefs.getStringSet(KEY_LINKED_CHILDREN, emptySet()) ?: emptySet()

    override fun backupForGuestSession() {
        val profile = get()
        prefs.edit().also { ed ->
            ed.putString(KEY_BACKUP_NICKNAME,          profile.nickname)
            ed.putString(KEY_BACKUP_AVATAR,            profile.avatar)
            ed.putString(KEY_BACKUP_ROLE,              profile.role)
            if (profile.firebaseUid != null)
                ed.putString(KEY_BACKUP_FIREBASE_UID,  profile.firebaseUid)
            else
                ed.remove(KEY_BACKUP_FIREBASE_UID)
            if (profile.pairingCode != null)
                ed.putString(KEY_BACKUP_PAIRING_CODE,  profile.pairingCode)
            else
                ed.remove(KEY_BACKUP_PAIRING_CODE)
            ed.putString(KEY_BACKUP_DEFAULT_TAB,       profile.defaultTab)
            ed.putInt(KEY_BACKUP_SELECTED_STATION,     profile.selectedStation)
            ed.putBoolean(KEY_BACKUP_SHOW_SYMPTOMS,    profile.showSymptoms)
            ed.putString(KEY_BACKUP_LANGUAGE,          prefs.getString(KEY_LANGUAGE, "et") ?: "et")
            if (prefs.contains(KEY_MONITORED_SYMPTOM_IDS)) {
                ed.putString(KEY_BACKUP_MONITORED_SYMPTOM_IDS, prefs.getString(KEY_MONITORED_SYMPTOM_IDS, ""))
            } else {
                ed.remove(KEY_BACKUP_MONITORED_SYMPTOM_IDS)
            }
            ed.putBoolean(KEY_IS_GUEST_SESSION,        true)
        }.apply()
    }

    override fun restoreFromBackup() {
        prefs.edit().also { ed ->
            ed.putString(KEY_NICKNAME,    prefs.getString(KEY_BACKUP_NICKNAME, "") ?: "")
            ed.putString(KEY_AVATAR,      prefs.getString(KEY_BACKUP_AVATAR, "🦊") ?: "🦊")
            ed.putString(KEY_ROLE,        prefs.getString(KEY_BACKUP_ROLE, UserProfile.ROLE_CHILD) ?: UserProfile.ROLE_CHILD)
            val backupUid = prefs.getString(KEY_BACKUP_FIREBASE_UID, null)
            if (backupUid != null) ed.putString(KEY_FIREBASE_UID, backupUid) else ed.remove(KEY_FIREBASE_UID)
            val backupCode = prefs.getString(KEY_BACKUP_PAIRING_CODE, null)
            if (backupCode != null) ed.putString(KEY_PAIRING_CODE, backupCode) else ed.remove(KEY_PAIRING_CODE)
            ed.putString(KEY_DEFAULT_TAB,     prefs.getString(KEY_BACKUP_DEFAULT_TAB, "") ?: "")
            ed.putInt(KEY_SELECTED_STATION,   prefs.getInt(KEY_BACKUP_SELECTED_STATION, OieStation.DEFAULT.id))
            ed.putBoolean(KEY_SHOW_SYMPTOMS,  prefs.getBoolean(KEY_BACKUP_SHOW_SYMPTOMS, true))
            ed.putString(KEY_LANGUAGE,        prefs.getString(KEY_BACKUP_LANGUAGE, "et") ?: "et")
            if (prefs.contains(KEY_BACKUP_MONITORED_SYMPTOM_IDS)) {
                val monitoredSymptomIds = prefs.getString(KEY_BACKUP_MONITORED_SYMPTOM_IDS, "")
                if (!monitoredSymptomIds.isNullOrBlank()) ed.putString(KEY_MONITORED_SYMPTOM_IDS, monitoredSymptomIds)
                else ed.remove(KEY_MONITORED_SYMPTOM_IDS)
            } else {
                ed.remove(KEY_MONITORED_SYMPTOM_IDS)
            }
            ed.putBoolean(KEY_IS_GUEST_SESSION, false)
            clearBackupKeys(ed)
        }.apply()
        publishProfile()
    }

    fun neutralizeLegacyGuestSession(): Boolean {
        val wasGuestSession = isGuestSession()
        if (wasGuestSession && hasGuestBackup()) {
            restoreFromBackup()
            return true
        }

        prefs.edit().also { ed ->
            if (wasGuestSession) ed.putBoolean(KEY_IS_GUEST_SESSION, false)
            clearBackupKeys(ed)
        }.apply()

        return wasGuestSession
    }

    override fun isGuestSession(): Boolean = prefs.getBoolean(KEY_IS_GUEST_SESSION, false)

    fun clearBackup() {
        prefs.edit().also { clearBackupKeys(it) }.apply()
    }

    private fun hasGuestBackup(): Boolean =
        prefs.contains(KEY_BACKUP_NICKNAME) ||
            prefs.contains(KEY_BACKUP_AVATAR) ||
            prefs.contains(KEY_BACKUP_ROLE) ||
            prefs.contains(KEY_BACKUP_FIREBASE_UID) ||
            prefs.contains(KEY_BACKUP_PAIRING_CODE) ||
            prefs.contains(KEY_BACKUP_DEFAULT_TAB) ||
            prefs.contains(KEY_BACKUP_SELECTED_STATION) ||
            prefs.contains(KEY_BACKUP_SHOW_SYMPTOMS) ||
            prefs.contains(KEY_BACKUP_LANGUAGE) ||
            prefs.contains(KEY_BACKUP_MONITORED_SYMPTOM_IDS)

    private fun clearBackupKeys(ed: android.content.SharedPreferences.Editor) {
        ed.remove(KEY_BACKUP_NICKNAME)
        ed.remove(KEY_BACKUP_AVATAR)
        ed.remove(KEY_BACKUP_ROLE)
        ed.remove(KEY_BACKUP_FIREBASE_UID)
        ed.remove(KEY_BACKUP_PAIRING_CODE)
        ed.remove(KEY_BACKUP_DEFAULT_TAB)
        ed.remove(KEY_BACKUP_SELECTED_STATION)
        ed.remove(KEY_BACKUP_SHOW_SYMPTOMS)
        ed.remove(KEY_BACKUP_LANGUAGE)
        ed.remove(KEY_BACKUP_MONITORED_SYMPTOM_IDS)
    }

    private companion object {
        const val PREFS_NAME                  = "user_profile"
        const val KEY_NICKNAME                = "nickname"
        const val KEY_AVATAR                  = "avatar"
        const val KEY_ROLE                    = "role"
        const val KEY_FIREBASE_UID            = "firebase_uid"
        const val KEY_PAIRING_CODE            = "pairing_code"
        const val KEY_LINKED_CHILDREN         = "linked_children"
        const val KEY_DEFAULT_TAB             = "default_tab"
        const val KEY_SELECTED_STATION        = "selected_station"
        const val KEY_SHOW_SYMPTOMS           = "show_symptoms"
        const val KEY_LANGUAGE                = "language"
        const val KEY_MONITORED_SYMPTOM_IDS   = "monitored_symptom_ids"
        const val KEY_IS_INACTIVE             = "is_inactive"
        const val KEY_PENDING_DELETION        = "pending_deletion"
        const val KEY_IS_GUEST_SESSION        = "is_guest_session"
        const val KEY_BACKUP_NICKNAME         = "backup_nickname"
        const val KEY_BACKUP_AVATAR           = "backup_avatar"
        const val KEY_BACKUP_ROLE             = "backup_role"
        const val KEY_BACKUP_FIREBASE_UID     = "backup_firebase_uid"
        const val KEY_BACKUP_PAIRING_CODE     = "backup_pairing_code"
        const val KEY_BACKUP_DEFAULT_TAB      = "backup_default_tab"
        const val KEY_BACKUP_SELECTED_STATION = "backup_selected_station"
        const val KEY_BACKUP_SHOW_SYMPTOMS    = "backup_show_symptoms"
        const val KEY_BACKUP_LANGUAGE         = "backup_language"
        const val KEY_BACKUP_MONITORED_SYMPTOM_IDS = "backup_monitored_symptom_ids"
    }
}
